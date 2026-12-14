# 1.8.2 launch record

The free release APK handed out on 14 December 2026 is
`CivilEngineerPro-free-release-debugkey-a2b6740e7.apk`, built by the `build` job of run 49328291534 from head
`a2b6740e7`. The app source in that build is master `41417716b`; the three commits between the first APK build and this
head change only `.github/workflows/free-release-candidate.yml`.

## What was verified, and how

The APK was installed and started on an API 33 emulator by the `launch` job of `free-release-candidate.yml`. The launch
was read by hand from that run's own artifact (`free-release-launch-evidence`, run 49328291534):

- `adb install -r` returned `Success`.
- The device's own package dump read back `versionCode=10`, `versionName=1.8.2`, `firstInstallTime=2026-12-14 16:13:19`.
  That is read off the installed app, not off the file name.
- `adb shell monkey -p com.civileg.app -c android.intent.category.LAUNCHER 1` injected the launcher intent, and 25
  seconds later `dumpsys window` reported
  `mCurrentFocus=Window{1d3d86f u0 com.civileg.app/com.civileg.app.MainActivity}` with the matching `mFocusedApp`
  activity record: the app was up and in front of the launcher.
- That run's logcat holds no `FATAL EXCEPTION` and no `beginning of crash`.
- `launch-01-home.png` in the same artifact is the home screen of the installed app.

## What the automated check said, and why it is not the record

The `launch` job is red on all three runs of this job, and each time the failure was inside the check rather than
anything the app did. The three ways it failed:

1. liveness was read with `adb shell pidof com.civileg.app`, which cannot see an app process through `adb shell` on
   this image; it returned nothing while the same run's window dump showed MainActivity focused.
2. the process and crash tests were written as multi-line `if` blocks, and the runner hands the block to `/usr/bin/sh`,
   which exited before either test ran.
3. the runner hands each line of `script:` to `/usr/bin/sh -c` as its own process, so `PROC` and `ACT`, set on one
   line, were unset on the next. Run 49328291534 failed with `PROCESS NOT RUNNING after launch: no com.civileg.app row
   in ps -A` in the same run whose `dumpsys window` shows `com.civileg.app/com.civileg.app.MainActivity` focused.

The check is fixed on top of this head - the whole test on one line, with that line's exit status as the verdict - and
re-dispatched. This file records that the build went out on the evidence above while the automated check was still
being fixed, and that the fix changes no app source: it touches this workflow and this note.

## What this record does not claim

The release APK was started and observed on a device; its individual pages were not opened on a device for this record.
Page evidence for the changes in 1.8.2 comes from the page-artifacts suite, which builds a debug APK from the same
source tree and screenshots each page.
