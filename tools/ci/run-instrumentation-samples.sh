#!/usr/bin/env bash
# Upgrade device case: build 14 (master b3bc3a62) is installed and seeded, then THIS build is installed over it
# with `adb install -r` (no uninstall, data kept), launched, framed, and the database file is read back.
# A fresh install is not this test. Result lines are written to migration/result.txt.
set +e
BASE_SHA=b3bc3a6200823b0bf397ed6e1e21dca8f0ec53d0
OUT=app/build/drawing-samples/migration
mkdir -p "$OUT" /tmp/mig-apks/old /tmp/mig-apks/new
RES="$OUT/result.txt"; : > "$RES"
fail=0
res() { echo "$1" | tee -a "$RES"; case "$1" in FAIL*) fail=1;; esac; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
pull_db() { # $1 = dir
  mkdir -p "$1"
  for f in civil_eg_database civil_eg_database-wal civil_eg_database-shm; do
    adb exec-out run-as "$PKG" cat "databases/$f" > "$1/$f" 2>/dev/null
    [ -s "$1/$f" ] || rm -f "$1/$f"
  done
}
dbq() { python3 - "$1" "$2" <<'PY'
import sqlite3, sys
c = sqlite3.connect(sys.argv[1]); q = sys.argv[2]
try:
    for r in c.execute(q): print("|".join(str(x) for x in r))
except Exception as e: print("ERR", e)
PY
}

# ---- 1. new build (this tree)
./gradlew assembleFreeDebug assembleFreeDebugAndroidTest --no-daemon
NEW_BUILD=$?
PKG=$(python3 -c 'import json; print(json.load(open("app/build/outputs/apk/free/debug/output-metadata.json"))["applicationId"])')
[ -z "$PKG" ] && { res "FAIL new build: no applicationId"; exit 1; }
cp app/build/outputs/apk/free/debug/*.apk /tmp/mig-apks/new/app.apk
cp app/build/outputs/apk/androidTest/free/debug/*.apk /tmp/mig-apks/new/test.apk
[ "$NEW_BUILD" -eq 0 ] && res "PASS new build compiled (assembleFreeDebug + assembleFreeDebugAndroidTest)" || { res "FAIL new build exit $NEW_BUILD"; exit 1; }
echo "package=$PKG head=$(git rev-parse HEAD)" >> "$RES"

# ---- 2. old build (master b3bc3a62, database version 14) with the seed test
git fetch --depth=1 origin "$BASE_SHA" 2>&1 | tail -1
rm -rf /tmp/oldtree; git worktree add --detach /tmp/oldtree "$BASE_SHA" 2>&1 | tail -1
SEED=app/src/androidTest/java/com/civileg/app/MigrationSeedTest.kt
cp tools/ci/migration/MigrationSeedTest.kt "/tmp/oldtree/$SEED"
( cd /tmp/oldtree && ./gradlew assembleFreeDebug assembleFreeDebugAndroidTest --no-daemon )
OLD_BUILD=$?
OLD_VER=$(grep -o "version = [0-9]*" /tmp/oldtree/app/src/main/java/com/civileg/app/db/AppDatabase.kt | head -1)
echo "old tree $BASE_SHA AppDatabase $OLD_VER" >> "$RES"
cp /tmp/oldtree/app/build/outputs/apk/free/debug/*.apk /tmp/mig-apks/old/app.apk
cp /tmp/oldtree/app/build/outputs/apk/androidTest/free/debug/*.apk /tmp/mig-apks/old/test.apk
[ "$OLD_BUILD" -eq 0 ] && res "PASS old build (b3bc3a62) compiled with the seed test" || { res "FAIL old build exit $OLD_BUILD"; exit 1; }

# ---- 3. install old, seed, launch
adb uninstall "$PKG" >/dev/null 2>&1
adb install -r /tmp/mig-apks/old/app.apk | tee -a "$OUT/adb-install.txt"
adb install -r -t /tmp/mig-apks/old/test.apk | tee -a "$OUT/adb-install.txt"
RUNNER=$(adb shell pm list instrumentation | grep "$PKG" | head -1 | sed -E 's/^instrumentation:([^ ]+) .*/\1/')
echo "runner=$RUNNER" >> "$RES"
adb shell am instrument -w -e class com.civileg.app.MigrationSeedTest "$RUNNER" > "$OUT/seed-instrument.txt" 2>&1
if grep -q "^OK (1 test)" "$OUT/seed-instrument.txt"; then res "PASS seed on the old build (project and stair design saved through the old app code)"; else res "FAIL seed on the old build, see seed-instrument.txt"; tail -20 "$OUT/seed-instrument.txt" >> "$RES"; fi
pull_db "$OUT/db-before"
BEFORE_VER=$(dbq "$OUT/db-before/civil_eg_database" "PRAGMA user_version")
echo "before upgrade user_version=$BEFORE_VER" >> "$RES"
[ "$BEFORE_VER" = "14" ] && res "PASS database before the upgrade is version 14" || res "FAIL database before the upgrade is version '$BEFORE_VER', expected 14"
dbq "$OUT/db-before/civil_eg_database" "select 'projects', count(*) from projects union all select 'designs', count(*) from designs" >> "$RES"
adb shell am force-stop "$PKG"; adb shell input keyevent KEYCODE_HOME; sleep 1
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 10
shot 01-old-build-launched
adb shell am force-stop "$PKG"

# ---- 4. install the new build OVER it (no uninstall), launch, check the migration
adb logcat -c
adb install -r /tmp/mig-apks/new/app.apk | tee -a "$OUT/adb-install.txt"
if grep -q "Success" "$OUT/adb-install.txt" && [ -n "$(adb shell run-as "$PKG" ls databases/civil_eg_database 2>/dev/null)" ]; then res "PASS new build installed over the old one, the old database file is still there"; else res "FAIL install-over, or the database file is gone after it"; fi
adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 12
shot 02-after-upgrade-launched
adb logcat -d -b all > "$OUT/logcat-after-upgrade.txt" 2>&1
if grep -E "Migration didn't properly handle|Room cannot verify the data integrity|IllegalStateException: Migration|FATAL EXCEPTION" "$OUT/logcat-after-upgrade.txt" > "$OUT/logcat-errors.txt"; then res "FAIL logcat after the upgrade has migration or crash lines, see logcat-errors.txt"; else res "PASS no migration or crash lines in logcat after the upgrade launch"; fi
PID=$(adb shell pidof "$PKG" | tr -d '\r'); [ -n "$PID" ] && res "PASS app process alive after the upgrade launch" || res "FAIL app process not running after the upgrade launch"
adb shell am force-stop "$PKG"
pull_db "$OUT/db-after"
D="$OUT/db-after/civil_eg_database"
AFTER_VER=$(dbq "$D" "PRAGMA user_version")
[ "$AFTER_VER" = "15" ] && res "PASS database version after the upgrade is 15" || res "FAIL database version after the upgrade is '$AFTER_VER', expected 15"
for t in project_sites plan_2d plan_2d_elements; do
  n=$(dbq "$D" "select name from sqlite_master where type='table' and name='$t'")
  [ "$n" = "$t" ] && res "PASS table $t exists after the upgrade" || res "FAIL table $t missing after the upgrade"
done
IDX=$(dbq "$D" "select name from sqlite_master where type='index' and tbl_name='plan_2d_elements'" | tr '\n' ' ')
echo "plan_2d_elements indexes: $IDX" >> "$RES"
case "$IDX" in *index_plan_2d_elements_projectId*) res "PASS index_plan_2d_elements_projectId exists";; *) res "FAIL index_plan_2d_elements_projectId missing";; esac
P=$(dbq "$D" "select count(*) from projects where name='Upgrade seed project'")
G=$(dbq "$D" "select count(*) from designs")
[ "$P" = "1" ] && res "PASS the version-14 project row survived the upgrade" || res "FAIL the seeded project row is not there after the upgrade (count '$P')"
[ "${G:-0}" -ge 1 ] 2>/dev/null && res "PASS the version-14 design row survived the upgrade (designs=$G)" || res "FAIL no design rows after the upgrade (count '$G')"
dbq "$D" "pragma integrity_check" >> "$RES"

# ---- 5. page frames on the upgraded data (instrumentation only: it never reinstalls and never clears data)
adb install -r -t /tmp/mig-apks/new/test.apk | tee -a "$OUT/adb-install.txt"
RUNNER=$(adb shell pm list instrumentation | grep "$PKG" | head -1 | sed -E 's/^instrumentation:([^ ]+) .*/\1/')
adb shell am instrument -w -e class com.civileg.app.MigrationUpgradeUiTest "$RUNNER" > "$OUT/upgrade-ui-instrument.txt" 2>&1
if grep -q "^OK (1 test)" "$OUT/upgrade-ui-instrument.txt"; then res "PASS upgrade UI case (projects list, project page, saved design, plan screen on the carried-over data)"; else res "FAIL upgrade UI case, see upgrade-ui-instrument.txt and upgrade-ui-steps.txt"; tail -25 "$OUT/upgrade-ui-instrument.txt" >> "$RES"; fi
mkdir -p "$OUT/ui"
adb exec-out run-as "$PKG" tar -C files/drawing-samples/upgrade -cf - . > "$OUT/ui.tar" 2>/dev/null && tar -xf "$OUT/ui.tar" -C "$OUT/ui"
adb logcat -d -b all > "$OUT/logcat-final.txt" 2>&1
cat "$OUT/ui/upgrade-ui-steps.txt" >> "$RES" 2>/dev/null
echo "overall_fail=$fail" >> "$RES"
exit $fail
