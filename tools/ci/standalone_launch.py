"""Launch the installed APK from the launcher (no instrumentation) and capture screens.
Usage: standalone_launch.py PACKAGE OUTDIR"""
import subprocess, sys, time, re, os
import xml.etree.ElementTree as ET
pkg, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
def adb(*a, **k):
    return subprocess.run(["adb", *a], capture_output=True, **k)
def shot(name):
    open(f"{out}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p").stdout)
def dump(name):
    adb("shell", "uiautomator", "dump", "/sdcard/w.xml")
    x = adb("shell", "cat", "/sdcard/w.xml").stdout.decode("utf8", "ignore")
    open(f"{out}/{name}.xml", "w").write(x)
    return x
def nodes(x):
    try: r = ET.fromstring(x)
    except Exception: return []
    res = []
    for n in r.iter("node"):
        t = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if m: res.append((t, [int(v) for v in m.groups()]))
    return res
def tap_text(words, name, exact=False):
    for _ in range(3):
        x = dump(name)
        ns = nodes(x)
        if exact: ns = sorted(ns, key=lambda nb: -nb[1][1])  # bottom-most first (tab bar)
        for t, b in ns:
            if b[2] - b[0] <= 0 or b[3] - b[1] <= 0: continue  # zero-area accessibility nodes would tap (0,0)
            lab = t.split("|")[0].strip()
            lab2 = t.split("|")[1].strip() if "|" in t else ""
            if (lab in words or lab2 in words) if exact else any(w in t for w in words):
                adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2))
                time.sleep(2); return True
        time.sleep(1)
    return False

def radio_nodes(x):
    """(bounds, checked) for every checkable node in the dump."""
    try: r = ET.fromstring(x)
    except Exception: return []
    res = []
    for n in r.iter("node"):
        if n.get("checkable") != "true": continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if m: res.append(([int(v) for v in m.groups()], n.get("checked") == "true"))
    return res
def tap_radio(label_frag, name):
    """Select the radio/checkable whose row carries the label containing label_frag.
    Compose radio rows: the text label is clickable=false; the checkable node sits beside it.
    Tap the checkable whose y-range contains the label's y-center; verify checked=true."""
    for _ in range(3):
        x = dump(name)
        lab = None
        for t, b in nodes(x):
            if label_frag in t and b[2] > b[0] and b[3] > b[1]:
                lab = b; break
        if lab is None: time.sleep(1); continue
        cy = (lab[1] + lab[3]) // 2
        for b, checked in radio_nodes(x):
            if b[1] - 10 <= cy <= b[3] + 10:
                if checked: return True
                adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2))
                time.sleep(1.5)
                x2 = dump(name + "-v")
                for b2, c2 in radio_nodes(x2):
                    if abs(((b2[1]+b2[3])//2) - ((b[1]+b[3])//2)) < 30 and c2: return True
                break
        time.sleep(1)
    return False
def scroll_to_anchor(frags, name, max_swipes=14):
    """Scroll toward the top until any of frags is on screen, or the page stops moving (top reached)."""
    last = None
    for _ in range(max_swipes):
        x = dump(name)
        if any(f in x for f in frags): return True
        if last is not None and x == last: return True  # cannot scroll further: we are at the top
        last = x
        scroll_top(2)
    return False
def dismiss_tip():
    """The PDF viewer's 'Viewing full screen' tip stays on top and swallows BACK; tap 'Got it'."""
    for t, b in nodes(dump("tip-check")):
        if t.split("|")[0].strip() in ("Got it", "GOT IT"):
            adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1); return True
    return False
def ensure_home():
    if os.path.exists("tools/ci/ALLPAGES_ONLY"): return True  # fresh app start per block: BACK would leave the app
    """Dismiss the PDF viewer tip, then press BACK until no in-page 'Back' button remains (the tab bar is always visible)."""
    dismiss_tip()
    for _ in range(5):
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
        dismiss_tip()
        x = dump("home-check")
        if not re.search(r'package="' + re.escape(pkg) + r'"[^>]*content-desc="Back"', x): break
    return True
adb("shell", "pm", "clear", pkg)
adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1")
t0 = time.time(); i = 0
while time.time() - t0 < 14:
    shot(f"splash-{i:02d}-{time.time()-t0:04.1f}s"); i += 1
time.sleep(4)
for _ in range(4):
    if not tap_text(["Wait"], "anr-wait0", exact=True): break
    time.sleep(2)
shot("home"); dump("home")
log = []
log.append(("design_tab", tap_text(["التصميم"], "d-design", exact=True))); shot("design")
log.append(("beam_card", tap_text(["كمر"], "d-beam"))); shot("beam-open"); dump("beam-open")
def scroll_up(n=3):
    for _ in range(n):
        adb("shell", "input", "swipe", "540", "1900", "540", "700", "300"); time.sleep(0.6)
def scroll_up_half(n=1):
    """Half-stride swipe for scroll-SEARCH: a full 1200px swipe can jump a 170px field past the viewport between dumps."""
    for _ in range(n):
        adb("shell", "input", "swipe", "540", "1900", "540", "1300", "300"); time.sleep(0.6)
def scroll_top(n=4):
    for _ in range(n):
        adb("shell", "input", "swipe", "540", "700", "540", "1900", "300"); time.sleep(0.4)
def edit_field(current, new, name, minh=100):
    """Tap the EditText whose text equals `current`, clear it, type `new`."""
    for t, b in nodes(dump(name)):
        if t == current + "|" and b[3] - b[1] > minh:
            adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(0.8)
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
            for _ in range(12): adb("shell", "input", "keyevent", "KEYCODE_DEL")
            if new: adb("shell", "input", "text", new)
            if b"mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
                adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(0.8)
            return True
    return False
def press_calc(name):
    for _ in range(2):
        if tap_text(["تصميم الكمرة الآن", "تصميم العمود الآن", "تحليل وحساب", "احسب", "Calculate"], name): return True
        scroll_up(2)
    return False

# Stair: open from the Design tab, design with the defaults, open the drawing's reinforcement tab
def stair_block():
    ensure_home()
    tap_text(["ليس الآن"], "stair-donate-dismiss"); time.sleep(1)
    ok = False
    log.append(("stair_design_tab", tap_text(["التصميم"], "stair-d-design", exact=True)))
    scroll_top(3)
    for _ in range(5):
        if tap_text(["السلالم"], "stair-find"): ok = True; break
        scroll_up(2)
    log.append(("stair_open", ok)); time.sleep(2); shot("stair-open")
    for _ in range(6):
        if tap_text(["تصميم السلم الآن"], "stair-calc-find"): log.append(("stair_calc", True)); break
        scroll_up(2)
    else: log.append(("stair_calc", False))
    time.sleep(3)
    for k in range(4):
        scroll_up(2); shot(f"stair-res-{k}"); dump(f"stair-res-{k}")
    log.append(("stair_reinf_tab", tap_text(["تسليح"], "stair-reinf-tab", exact=True))); time.sleep(2)
    shot("stair-reinf-0"); dump("stair-reinf-0")
    scroll_up(1); shot("stair-reinf-1")
    for t in ("واجهة", "قطاع"):
        log.append(("stair_tab_" + t, tap_text([t], "stair-tab-" + t, exact=True))); time.sleep(2); shot("stair-tab-" + t)
    # export: DXF chip on the drawing card, then the PDF report button (files are pulled at the end)
    try:
        log.append(("stair_reinf_tab2", tap_text(["تسليح"], "stair-reinf-tab2", exact=True))); time.sleep(2)
        log.append(("stair_dxf_tap", tap_text(["DXF"], "stair-dxf", exact=True))); time.sleep(5)
        shot("stair-dxf-after")
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
        scroll_top(4)
        pdf_ok = False
        for _ in range(18):
            if tap_text(["تقرير PDF", "PDF Report"], "stair-pdf-find"): pdf_ok = True; break
            scroll_up(3)
        log.append(("stair_pdf_tap", pdf_ok)); time.sleep(8); shot("stair-pdf-after")
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
    except Exception as e:
        log.append(("stair_export_exception", repr(e)))
def stair_unsupported():
    """Re-open Stair, pick the cantilever type (not implemented) and design; capture what is offered."""
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], "su-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(5):
        if tap_text(["السلالم"], "su-find"): ok = True; break
        scroll_up(2)
    log.append(("su_open", ok)); time.sleep(2)
    log.append(("su_type_menu", tap_text(["قلبة واحدة", "Single Flight"], "su-type"))); time.sleep(1); shot("su-menu")
    log.append(("su_pick_cantilever", tap_text(["درج كابولي", "Cantilever"], "su-pick"))); time.sleep(1); shot("su-picked")
    for _ in range(6):
        if tap_text(["تصميم السلم الآن"], "su-calc-find"): log.append(("su_calc", True)); break
        scroll_up(2)
    else: log.append(("su_calc", False))
    time.sleep(3)
    shot("su-after-calc")
    open(f"{out}/su-crash-log.txt", "wb").write(adb("logcat", "-b", "crash", "-d").stdout)
    open(f"{out}/su-app-log.txt", "wb").write(adb("logcat", "-d", "-t", "4000", "-s", "AndroidRuntime:E", "ActivityManager:I", "DEBUG:I").stdout)
    for k in range(3):
        scroll_up(2); shot(f"su-res-{k}"); dump(f"su-res-{k}")
def stair_codes():
    """Open Stair again and design the default flight under the American and then the Saudi code."""
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], "sc-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(5):
        if tap_text(["السلالم"], "sc-find"): ok = True; break
        scroll_up(2)
    log.append(("sc_open", ok)); time.sleep(2)
    for label, tag in (("American Code", "ACI"), ("Saudi Code", "SBC")):
        scroll_top(8)
        picked = False
        for _ in range(6):
            if tap_text([label], "sc-pick-" + tag): picked = True; break
            if _ % 2 == 0: scroll_up(1)
            else: scroll_top(8)
        log.append(("sc_pick_" + tag, picked)); time.sleep(1); shot("sc-" + tag + "-picked")
        for _ in range(6):
            if tap_text(["تصميم السلم الآن"], "sc-calc-" + tag): log.append(("sc_calc_" + tag, True)); break
            scroll_up(2)
        else: log.append(("sc_calc_" + tag, False))
        time.sleep(3)
        for k in range(4):
            scroll_up(2); shot(f"sc-{tag}-res-{k}"); dump(f"sc-{tag}-res-{k}")
        # Stair PDF export request for this lane (evidence of the export path, then dismiss)
        if tag == "SBC":
            pdf_ok = False
            for _ in range(14):
                if tap_text(["تقرير PDF", "PDF"], "sc-pdf-find"): pdf_ok = True; break
                scroll_top(1)  # one swipe per try: two at a time skipped past the button
            log.append(("sc_pdf_tap_" + tag, pdf_ok)); time.sleep(4)
            # dismiss the system "Viewing full screen" notice so the viewer pages are visible
            if not tap_text(["Got it", "حسنًا", "حسناً"], "sc-pdf-gotit"):
                # the notice is a system overlay missing from the dump: tap where its "Got it" sits (79% x, 27% y)
                wm = adb("shell", "wm", "size").stdout.decode(errors="ignore")
                mm = re.search(r"(\d+)x(\d+)", wm)
                if mm:
                    adb("shell", "input", "tap", str(int(int(mm.group(1)) * 0.79)), str(int(int(mm.group(2)) * 0.27))); time.sleep(1.5)
            shot("sc-" + tag + "-pdf"); dump("sc-" + tag + "-pdf")
            for k in range(1, 6):
                adb("shell", "input", "swipe", "540", "1900", "540", "500", "400"); time.sleep(1)
                shot("sc-" + tag + "-pdf-" + str(k))
            # Best effort: pull the generated PDF itself for text extraction
            fl = adb("shell", "find", "/sdcard", "/data/user/0/" + pkg, "-name", "Stair_Report*.pdf").stdout.decode(errors="ignore").split()
            for k2, fp in enumerate(fl[:2]):
                open(f"{out}/stair-report-{k2}.pdf", "wb").write(adb("exec-out", "run-as", pkg, "cat", fp).stdout if fp.startswith("/data") else adb("exec-out", "cat", fp).stdout)
            open(f"{out}/stair-report-paths.txt", "w").write("\n".join(fl))
            adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)  # leave the PDF viewer
            shot("sc-" + tag + "-pdf-closed")
    open(f"{out}/sc-crash-log.txt", "wb").write(adb("logcat", "-b", "crash", "-d").stdout)
def stair_beam_block():
    """Stair supported on beams: tick the option, fill the beam and stirrup inputs, design, export the DXF."""
    restart_app()  # a fresh start lands on the app home screen; BACK there would leave the app (ensure_home pressed BACK and showed the launcher)
    log.append(("beam_stair_design_tab", tap_text(["التصميم"], "bs-d-design", exact=True)))
    scroll_top(3)
    ok = False
    for _ in range(5):
        if tap_text(["السلالم"], "bs-find"): ok = True; break
        scroll_up(2)
    log.append(("beam_stair_open", ok)); time.sleep(2)
    ticked = False
    for _ in range(8):
        if tap_text(["السلم محمول على كمرات"], "bs-check"): ticked = True; break
        scroll_up(1)
    log.append(("beam_stair_tick", ticked)); time.sleep(1)
    for label, val in (("عرض الكمرة", "250"), ("ارتفاع الكمرة", "500"), ("الغطاء الخرساني للكمرة", "25"),
                       ("قطر الكانة", "8"), ("تباعد الكانات", "150"), ("بحر الكمرة", "3.9")):
        got = False
        for _ in range(4):
            if tap_text([label], "bs-f-" + label.split()[0]):
                adb("shell", "input", "text", val)
                if b"mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
                    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(0.8)
                got = True; break
            scroll_up(1)
        log.append(("beam_field_" + label.split()[0], got))
    shot("beam-stair-fields")
    for _ in range(8):
        if tap_text(["تصميم السلم الآن"], "bs-calc"): log.append(("beam_stair_calc", True)); break
        scroll_up(2)
    else: log.append(("beam_stair_calc", False))
    time.sleep(4)
    log.append(("beam_stair_reinf_tab", tap_text(["تسليح"], "bs-reinf", exact=True))); time.sleep(2)
    shot("beam-stair-reinf")
    log.append(("beam_stair_dxf_tap", tap_text(["DXF"], "bs-dxf", exact=True))); time.sleep(5)
    shot("beam-stair-dxf-after")
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
def stair_invalid():
    """Re-open Stair, set the flight width to 0 (invalid) and press design; capture the field error and whether a result appears."""
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], "inv-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(5):
        if tap_text(["السلالم"], "inv-find"): ok = True; break
        scroll_up(2)
    log.append(("inv_open", ok)); time.sleep(2); scroll_top(4)
    log.append(("inv_edit_width_0", edit_field("1200", "0", "inv-edit"))); time.sleep(1); shot("inv-field")
    for _ in range(6):
        if tap_text(["تصميم السلم الآن"], "inv-calc"): log.append(("inv_calc", True)); break
        scroll_up(2)
    else: log.append(("inv_calc", False))
    time.sleep(3); shot("inv-after-calc"); dump("inv-after-calc")
    for k in range(2):
        scroll_up(2); shot(f"inv-res-{k}"); dump(f"inv-res-{k}")
    scroll_top(6); shot("inv-top"); dump("inv-top")
def frame_block():
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], "fr-d-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(10):
        if tap_text(["تحليل الإطارات"], "fr-find"): ok = True; break
        scroll_up(1)
    log.append(("frame_open", ok)); time.sleep(3); shot("frame-open"); dump("frame-open")
    log.append(("frame_hint_expand", tap_text(["إظهار تلميح الأداة"], "fr-hint"))); time.sleep(1); shot("frame-hint-open"); dump("frame-hint-open")
    log.append(("frame_hint_collapse", tap_text(["اضغط للإخفاء"], "fr-hint2"))); time.sleep(1); shot("frame-hint-closed")
    # Explicit small model (NOT the user's frame): built-in simple portal template, 6 m span, 4 m height, 20 kN/m
    log.append(("frame_menu", tap_text(["Actions"], "fr-actions"))); time.sleep(1)
    log.append(("frame_templates", tap_text(["Templates"], "fr-templates"))); time.sleep(1)
    log.append(("frame_portal", tap_text(["إطار بوابة بسيط"], "fr-portal"))); time.sleep(2); shot("frame-portal"); dump("frame-portal")
    log.append(("frame_solve", tap_text(["تحليل"], "fr-solve", exact=True))); time.sleep(5); shot("frame-solved"); dump("frame-solved")
    time.sleep(5); shot("frame-solved-late"); dump("frame-solved-late")
    log.append(("frame_results_tab", tap_text(["النتائج"], "fr-results", exact=True))); time.sleep(3); shot("frame-results"); dump("frame-results")
    log.append(("frame_back_draw", tap_text(["الرسم"], "fr-draw", exact=True))); time.sleep(2)
    for t in ("SFD", "AFD", "BMD"):
        log.append(("frame_diag_" + t, tap_text([t], "fr-diag-" + t, exact=True))); time.sleep(2); shot("frame-diag-" + t)
    log.append(("frame_hint_expand2", tap_text(["إظهار تلميح الأداة"], "fr-hint3"))); time.sleep(1); shot("frame-portal-hint")
    log.append(("frame_view_tab", tap_text(["العرض والنتائج"], "fr-viewtab"))); time.sleep(3); shot("frame-view-BMD"); dump("frame-view-BMD")
    for t in ("SFD", "AFD"):
        log.append(("frame_view_" + t, tap_text([t], "fr-view-" + t, exact=True))); time.sleep(2); shot("frame-view-" + t)
def plan2d_slice0():
    """Plan2DScreen (PR 183, slice 0) is reached from the Tools hub, not the bottom '2D' tab (that is BuildingDesignerScreen).
    Open it, add a footing type with the defaults, select it, tap three grid nodes, read the quantities, press the DXF export."""
    try:
        sz = adb("shell", "wm", "size").stdout.decode().split()[-1]
        W, H = [int(v) for v in sz.split("x")]
        dens = W / 411.0
        restart_app(); dismiss_not_responding()
        tap_text(["ليس الآن"], "p2-donate-dismiss"); time.sleep(1)
        log.append(("p2_tools_tab", tap_text(["صندوق الأدوات"], "p2-tools", exact=True))); time.sleep(2)
        scroll_top(3); shot("p2-hub"); dump("p2-hub")
        found = False
        for _ in range(6):
            x = dump("p2-hub-find")
            c = sorted([b for t, b in nodes(x) if t.split("|")[0].strip().startswith("مخطط 2D") and b[2] > b[0] and b[3] < H - 300], key=lambda b: b[1])
            if c:
                b = c[0]; adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); found = True; time.sleep(3); break
            scroll_up(2)
        log.append(("p2_open", found))
        shot("p2-open"); dump("p2-open")
        sweep("p2-page", 6)
        scroll_top(8)
        ok = False
        for _ in range(8):
            if tap_text(["إضافة نوع قاعدة"], "p2-addft"): ok = True; break
            scroll_up(1)
        log.append(("p2_add_footing_type", ok)); time.sleep(3)
        shot("p2-after-add"); dump("p2-after-add")
        chip = None
        for t, b in nodes(dump("p2-chip")):
            if t.split("|")[0].strip("\u2066\u2069 ").startswith("FT1") and b[2] > b[0]: chip = b
        log.append(("p2_chip_visible", chip is not None))
        if chip is None: return
        adb("shell", "input", "tap", str((chip[0]+chip[2])//2), str((chip[1]+chip[3])//2)); time.sleep(1)
        cl = int(12 * dens); ch = int(320 * dens); cw = W - 2 * cl
        def anchors():
            r = {}
            for t, bb in nodes(dump("p2-anchor")):
                if bb[2] <= bb[0] or bb[3] <= bb[1]: continue
                lab = t.split("|")[0].strip()
                if lab.strip("\u2066\u2069 ").startswith("FT1") and "chip" not in r: r["chip"] = bb
                if "إضافة نوع قاعدة" in lab: r["btn"] = bb
            return r
        a0 = anchors(); dy = 0
        ct = a0["chip"][3] + int(10 * dens)
        if ct + ch > H - 320:
            adb("shell", "input", "swipe", "540", "1700", "540", "1100", "400"); time.sleep(1.5)
            a1 = anchors()
            for k in ("chip", "btn"):
                if k in a0 and k in a1: dy = a1[k][1] - a0[k][1]; break
            else: log.append(("p2_anchor_lost", True))
        log.append(("p2_scroll_dy", dy))
        ct = a0["chip"][3] + int(10 * dens) + dy
        scale = min((cw - 48) / 19000.0, (ch - 48) / 12000.0)
        ox = cl + 24 + 2000 * scale; oy = ct + ch - 24 - 2000 * scale
        shot("p2-selected")
        def chip_y():
            for tt, bb in nodes(dump("p2-chipy")):
                if tt.split("|")[0].strip("\u2066\u2069 ").startswith("FT1") and bb[2] > bb[0] and bb[3] > bb[1]: return bb[1]
            return None
        yref = chip_y()
        if yref is not None:
            ct = yref + (a0["chip"][3] - a0["chip"][1]) + int(17.5 * dens)
            ox = cl + 24 + 2000 * scale; oy = ct + ch - 24 - 2000 * scale
        for k, (i, j) in enumerate(((0, 0), (1, 0), (2, 1))):
            yc = chip_y()
            if yc is not None:
                ct = yc + (a0["chip"][3] - a0["chip"][1]) + int(17.5 * dens)
                ox = cl + 24 + 2000 * scale; oy = ct + ch - 24 - 2000 * scale
            px = int(ox + i * 5000 * scale); py = int(oy - j * 4000 * scale)
            adb("shell", "input", "tap", str(px), str(py)); time.sleep(2)
            shot(f"p2-placed-{k}"); dump(f"p2-placed-{k}")
            adb("shell", "input", "swipe", "540", "1500", "540", "900", "400"); time.sleep(1.5)
            shot(f"p2-table-after-{k}"); xt = dump(f"p2-table-after-{k}")
            labs = set()
            for tt, bb in nodes(xt):
                for m in re.finditer(r"(?<![A-Za-z0-9])F(\d+)(?![A-Za-z0-9])", tt.replace("\u2066", "").replace("\u2069", "")): labs.add(m.group(1))
            log.append((f"p2_placed_count_{k}", len(labs), k + 1))
            if len(labs) != k + 1:
                log.append(("p2_FAILED_placed_count_mismatch", True)); return
            adb("shell", "input", "swipe", "540", "900", "540", "1500", "400"); time.sleep(1.5)
            y1 = chip_y()
            for _ in range(3):
                if yref is None or y1 is None or abs(y1 - yref) <= 6: break
                d = y1 - yref
                # chip lower than reference (d > 0): drag content up by d; higher (d < 0): drag down by |d|
                adb("shell", "input", "swipe", "540", "1200", "540", str(1200 - d), "600"); time.sleep(1.5)
                y1 = chip_y()
            log.append((f"p2_place_{k}_drift", None if y1 is None or yref is None else y1 - yref))
        # bring the export button into view, then tap it
        ok = False
        for _ in range(8):
            hit = None
            for tt, bb in nodes(dump("p2-dxf-find")):
                if "تصدير AutoCAD" in tt and bb[2] > bb[0] and bb[3] > bb[1]: hit = bb
            if hit and hit[3] < H - 330 and hit[1] > 300:
                adb("shell", "input", "tap", str((hit[0]+hit[2])//2), str((hit[1]+hit[3])//2)); ok = True; break
            adb("shell", "input", "swipe", "540", "1500", "540", "1000", "400"); time.sleep(1.2)
        log.append(("p2_dxf_tapped", ok))
        for n, d in enumerate((1.5, 3, 4)):
            time.sleep(d); shot(f"p2-dxf-{n}"); dump(f"p2-dxf-{n}")
        r = adb("shell", "run-as", pkg, "ls", "-l", "cache/Plan_2D.dxf")
        log.append(("p2_dxf_file", (r.stdout.decode() + r.stderr.decode()).strip()))
    except Exception as e:
        log.append(("p2_exception", repr(e)))

def stale_block(label, prefix, calc_words, calc_exact, field, newval, badval=None):
    """Open a page, solve with default inputs, edit one input, and prove the old result disappears."""
    try:
        restart_app()
        tap_text(["التصميم"], prefix + "-tab", exact=True); scroll_top(3)
        found = False
        for _ in range(6):
            if tap_text([label], prefix + "-find"): found = True; break
            scroll_up(2)
        log.append((prefix + "_open", found)); time.sleep(2)
        shot(prefix + "-open")
        scroll_top(4)
        ok = False
        for _ in range(8):
            if tap_text(calc_words, prefix + "-calc-find", exact=calc_exact): ok = True; break
            scroll_up(2)
        log.append((prefix + "_calc", ok)); time.sleep(5)
        shot(prefix + "-solved"); dump(prefix + "-solved")
        for k in (1, 2, 3):
            scroll_up(3); time.sleep(1); shot(prefix + f"-solved-r{k}"); dump(prefix + f"-solved-r{k}")
        scroll_top(24)
        log.append((prefix + "_edit", edit_field(field, newval, prefix + "-edit", 60))); time.sleep(1.5)
        shot(prefix + "-edited-top")
        scroll_up(4); time.sleep(1)
        shot(prefix + "-edited"); dump(prefix + "-edited")
        scroll_up(4); shot(prefix + "-edited-2"); dump(prefix + "-edited-2")
        # recalculate with the edited input so the result values can be compared with the first solve
        scroll_top(24)
        ok2 = False
        for _ in range(8):
            if tap_text(calc_words, prefix + "-recalc-find", exact=calc_exact): ok2 = True; break
            scroll_up(2)
        log.append((prefix + "_recalc", ok2)); time.sleep(5)
        shot(prefix + "-recalc"); dump(prefix + "-recalc")
        for k in (1, 2, 3):
            scroll_up(3); time.sleep(1); shot(prefix + f"-recalc-r{k}"); dump(prefix + f"-recalc-r{k}")
        if badval is not None:
            scroll_top(24)
            log.append((prefix + "_bad_edit", edit_field(newval, badval, prefix + "-bad", 60))); time.sleep(1)
            for _ in range(8):
                if tap_text(calc_words, prefix + "-bad-calc", exact=calc_exact): break
                scroll_up(2)
            time.sleep(3); shot(prefix + "-invalid"); dump(prefix + "-invalid")
            scroll_top(8); shot(prefix + "-invalid-top")
    except Exception as e:
        log.append((prefix + "_stale_exception", repr(e)))
def dismiss_not_responding():
    """The emulator launcher sometimes shows an 'isn't responding' dialog; choose Wait so it cannot cover the app."""
    for _ in range(2):
        if not tap_text(["Wait"], "anr-wait", exact=True): break
        time.sleep(1.5)
def restart_app():
    adb("shell", "am", "force-stop", pkg); time.sleep(2)
    adb("shell", "monkey", "-p", pkg, "-c", "android.intent.category.LAUNCHER", "1"); time.sleep(8)
    dismiss_not_responding()
def pile_block():
    """Pile screen: default inputs, design, status card sweep, PDF request; exported PDFs are pulled afterwards."""
    try:
        restart_app()
        tap_text(["التصميم"], "pile-tab", exact=True); scroll_top(3)
        ok = False
        for _ in range(6):
            if tap_text(["الخوازيق"], "pile-find"): ok = True; break
            scroll_up(2)
        log.append(("pile_open", ok)); time.sleep(2)
        shot("pile-open"); dump("pile-open")
        for _ in range(8):
            if tap_text(["تصميم الأساسات العميقة"], "pile-calc-find"): log.append(("pile_calc", True)); break
            scroll_up(2)
        else: log.append(("pile_calc", False))
        time.sleep(4)
        for k in range(5):
            shot(f"pile-res-{k}"); dump(f"pile-res-{k}"); scroll_up(2)
        for k in range(12):
            scroll_up(1); shot(f"pile-sweep-{k}"); dump(f"pile-sweep-{k}")
        pdf_ok = False
        for _ in range(10):
            if tap_text(["PDF"], "pile-pdf-find"): pdf_ok = True; break
            scroll_top(1)
        log.append(("pile_pdf_tap", pdf_ok)); time.sleep(6)
        shot("pile-pdf-after"); dump("pile-pdf-after")
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    except Exception as e:
        log.append(("pile_exception", repr(e)))
def pull_exported_pdfs():
    ls = adb("shell", "run-as", pkg, "find", ".", "-name", "*.pdf", "-o", "-name", "*.dxf").stdout.decode("utf8", "ignore")
    ls += adb("shell", "find", f"/sdcard/Android/data/{pkg}", "-name", "*.pdf", "-o", "-name", "*.dxf").stdout.decode("utf8", "ignore")
    ls += adb("shell", "find", "/sdcard/Download", "/sdcard/Documents", "-name", "*.dxf", "-o", "-name", "*.pdf").stdout.decode("utf8", "ignore")
    open(f"{out}/pdf-files.txt", "w").write(ls)
    for pth in [l.strip() for l in ls.splitlines() if l.strip().startswith("/sdcard/")][:14]:
        subprocess.run(["adb", "pull", pth, f"{out}/exported-" + os.path.basename(pth)], capture_output=True)
    for pth in [l.strip() for l in ls.splitlines() if l.strip().startswith("./")][:4]:
        d = adb("shell", "run-as", pkg, "cat", pth).stdout
        open(f"{out}/exported-" + os.path.basename(pth), "wb").write(d)
def install_viewer():
    """Free open-source PDF viewer (Fossify Documents, F-Droid) so the exported PDF can be opened on the emulator."""
    import urllib.request, hashlib
    try:
        d = urllib.request.urlopen("https://f-droid.org/repo/org.fossify.documents_30.apk", timeout=90).read()
        open("/tmp/viewer.apk", "wb").write(d)
        r = subprocess.run(["adb", "install", "-r", "/tmp/viewer.apk"], capture_output=True)
        log.append(("viewer_installed", r.stdout.decode()[:60].strip() + " sha=" + hashlib.sha256(d).hexdigest()[:12]))
    except Exception as e:
        log.append(("viewer_install_exception", repr(e)))
def pdf_pages(prefix):
    for k in range(5):
        time.sleep(2); shot(f"{prefix}-p{k}"); dump(f"{prefix}-p{k}")
        adb("shell", "input", "swipe", "540", "1700", "540", "500", "300")
def combined_block():
    install_viewer()
    """Combined footing: fresh app, Design tab, footing page, pick the type 'مشتركة', set Pu1 800, calculate, sweep, export PDF; input-change Pu1 800 -> 1600, recalculate, sweep, export again. The combined form has Pu1/Pu2 (factored loads) and no Ps field."""
    restart_app(); dismiss_not_responding()
    tap_text(["ليس الآن"], "cb-donate-dismiss"); time.sleep(1)
    tap_text(["التصميم"], "cb-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(6):
        if tap_text(["القواعد"], "cb-find", exact=True): ok = True; break
        scroll_up(2)
    log.append(("combined_open", ok)); time.sleep(2)
    log.append(("combined_type_menu", tap_text(["منفصلة"], "cb-type-menu"))); time.sleep(1)
    log.append(("combined_type_pick", tap_text(["مشتركة"], "cb-type-pick"))); time.sleep(1)
    shot("combined-inputs"); dump("combined-inputs")
    log.append(("combined_pu1_800", edit_field("1200", "800", "cb-pu1"))); time.sleep(1)
    shot("combined-pu1-typed"); dump("combined-pu1-typed")
    for _ in range(8):
        if tap_text(["تصميم القاعدة الآن"], "cb-calc"): log.append(("combined_calc", True)); break
        scroll_up(2)
    else: log.append(("combined_calc", False))
    time.sleep(4)
    for k in range(8):
        scroll_up(2); shot(f"combined-res-{k}"); dump(f"combined-res-{k}")
    try:
        scroll_top(8); pdf_ok = False
        for _ in range(18):
            if tap_text(["تقرير PDF", "PDF Report"], "cb-pdf-find"): pdf_ok = True; break
            scroll_up(2)
        log.append(("combined_pdf_800_tap", pdf_ok)); time.sleep(8); pdf_pages("combined-pdf-800")
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
    except Exception as e:
        log.append(("combined_pdf_800_exception", repr(e)))
    scroll_top(8); changed = False
    for _ in range(20):
        if edit_field("800", "1600", "cb-pu1-change"): changed = True; break
        scroll_up(1)
    log.append(("combined_pu1_changed_1600", changed)); time.sleep(1)
    shot("combined-pu1-1600"); dump("combined-pu1-1600")
    for _ in range(8):
        if tap_text(["تصميم القاعدة الآن"], "cb-calc2"): log.append(("combined_calc2", True)); break
        scroll_up(2)
    else: log.append(("combined_calc2", False))
    time.sleep(4)
    for k in range(8):
        scroll_up(2); shot(f"combined-chg-{k}"); dump(f"combined-chg-{k}")
    try:
        scroll_top(8); pdf_ok = False
        for _ in range(18):
            if tap_text(["تقرير PDF", "PDF Report"], "cb-pdf-find2"): pdf_ok = True; break
            scroll_up(2)
        log.append(("combined_pdf_1600_tap", pdf_ok)); time.sleep(8); pdf_pages("combined-pdf-1600")
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
    except Exception as e:
        log.append(("combined_pdf_1600_exception", repr(e)))

def edit_nodes(x):
    """(text, bounds) for EditText-class nodes (Compose TextFields)."""
    try: r = ET.fromstring(x)
    except Exception: return []
    res = []
    for n in r.iter("node"):
        if "EditText" not in (n.get("class") or ""): continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if m: res.append((n.get("text") or "", [int(v) for v in m.groups()]))
    return res
def label_field(x, label_frag):
    """The EditText belonging to the label containing label_frag: horizontal overlap with the label decides (side-by-side
    fields share the label row's y, so vertical distance alone crosses pairs - rib height vs topping, 2026-12-01 bR run)."""
    ns = nodes(x)
    lab = None
    for t, b in ns:
        if label_frag in t and b[2] > b[0] and b[3] > b[1] and "EditText" not in t:
            lab = b; break
    if not lab: return None
    lcy = (lab[1] + lab[3]) // 2
    best = None
    for t, b in edit_nodes(x):
        # the floating label sits ON its field's top border: its centre must be inside the field vertically (small
        # margin above). A wider window also admits the field a full ROW up (bS: rib-height label tied to the
        # spacing field and every h/topping set landed one row up while self-verifying).
        if not (b[1] - 40 <= lcy <= b[3]): continue
        overlap = max(0, min(b[2], lab[2]) - max(b[0], lab[0]))
        score = (overlap, -abs(((b[0] + b[2]) // 2) - ((lab[0] + lab[2]) // 2)), -abs(((b[1] + b[3]) // 2) - lcy))
        if best is None or score > best[0]: best = (score, b)
    return best[1] if best and best[0][0] > 0 else None
def waffle_set(label_frag, new, name, top=False):
    """Set the field at the label containing label_frag to new (digits; empty clears). Scroll-searches from the top at
    half stride. Taps ONLY the label-associated EditText and verifies THAT field's value afterwards (never any-field)."""
    top = top or name.startswith("hordi-")
    if top: scroll_to_anchor(["خواص المواد", "إعدادات"], name + "-top")
    else: scroll_to_anchor(["حالة الارتكاز", "اختر حالة الارتكاز"], name + "-top")
    for attempt in range(14 if top else 24):
        x = dump(name)
        b = label_field(x, label_frag)
        if b:
            adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(0.8)
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
            for _ in range(12): adb("shell", "input", "keyevent", "KEYCODE_DEL")
            if new: adb("shell", "input", "text", new)
            if b"mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
                adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(0.8)
            if True:
                x2 = dump(name + "-v")
                b2 = label_field(x2, label_frag)
                if b2 is None: return False
                cur = ""
                for t, bb in edit_nodes(x2):
                    if bb == b2: cur = t.strip(); break
                if cur != new:
                    if attempt < (12 if top else 22):
                        # value did not land: reset to the top and re-search instead of ratcheting down past the form
                        if top: scroll_to_anchor(["خواص المواد", "إعدادات"], name + "-retry")
                        else: scroll_to_anchor(["حالة الارتكاز", "اختر حالة الارتكاز", "إعدادات"], name + "-retry")
                        continue
                    return False
            return True
        scroll_up_half(1)
    return False
def waffle_design(tag):
    scroll_top(4)
    for _ in range(8):
        if tap_text(["تصميم البلاطة"], tag): return True
        scroll_up(2)
    return False
def waffle_capture(tag):
    scroll_to_anchor(["حالة الارتكاز", "اختر حالة الارتكاز", "تصميم البلاطة"], tag + "-anchor"); time.sleep(2); shot(tag + "-top"); dump(tag + "-top")
    for k in range(7):
        scroll_up(1); shot(tag + "-s" + str(k)); dump(tag + "-s" + str(k))
def waffle_pdf(tag):
    ok = False
    for _ in range(20):
        if tap_text(["Export PDF", "تصدير PDF"], tag + "-pdf"): ok = True; break
        scroll_up(2)
    log.append((tag + "_pdf_tap", ok)); time.sleep(8); shot(tag + "-export"); dump(tag + "-export")
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2); dismiss_not_responding()
def waffle_block():
    """Waffle slab S0-S10 per waffle-device-run-48247142 (13-patch build). Executes the steps and captures frames; the expected numbers are checked at frame review."""
    restart_app(); dismiss_not_responding()
    tap_text(["ليس الآن"], "wf-donate"); time.sleep(1)
    tap_text(["التصميم"], "wf-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(8):
        if tap_text(["بلاطة Waffle"], "wf-find"): ok = True; break
        scroll_up(2)
    log.append(("waffle_open", ok)); time.sleep(2)
    scroll_top(4); shot("wf-S0"); dump("wf-S0")
    # S1: design with no support case selected
    log.append(("wf_s1_design", waffle_design("wf-s1"))); time.sleep(4); waffle_capture("wf-S1")
    # S2: simply supported on beams, defaults - page FAILs on the shear clause
    scroll_to_anchor(["حالة الارتكاز"], "wf-s2-top"); log.append(("wf_s2_beams_radio", tap_radio("ارتكاز بسيط على كمرات", "wf-s2-beams"))); time.sleep(1)
    log.append(("wf_s2_design", waffle_design("wf-s2"))); time.sleep(4); waffle_capture("wf-S2")
    waffle_pdf("wf-S2")
    # S3: additional dead load 3 -> 4
    log.append(("wf_s3_dead4", waffle_set("الحمل الدائم الإضافي", "4", "wf-s3-set"))); time.sleep(1)
    shot("wf-S3a"); dump("wf-S3a")
    waffle_design("wf-s3b"); time.sleep(4); waffle_capture("wf-S3b")
    # S4: live 3 -> 6 - NOT ASSESSED (live > 5)
    log.append(("wf_s4_live6", waffle_set("الحمل الحي", "6", "wf-s4-set"))); time.sleep(1)
    shot("wf-S4a"); dump("wf-S4a")
    waffle_design("wf-s4b"); time.sleep(4); waffle_capture("wf-S4b")
    # S5: live back to 3, on columns - NOT ASSESSED
    log.append(("wf_s5_live3", waffle_set("الحمل الحي", "3", "wf-s5-set"))); time.sleep(1)
    scroll_to_anchor(["حالة الارتكاز"], "wf-s5-top"); log.append(("wf_s5_cols_radio", tap_radio("على أعمدة", "wf-s5-cols"))); time.sleep(1)
    shot("wf-S5a"); dump("wf-S5a")
    waffle_design("wf-s5b"); time.sleep(4); waffle_capture("wf-S5b")
    # S6: back on beams, SBC chip - geometry rows only
    scroll_to_anchor(["حالة الارتكاز"], "wf-s6-top"); log.append(("wf_s6_beams_radio", tap_radio("ارتكاز بسيط على كمرات", "wf-s6-beams"))); time.sleep(1)
    tap_text(["SBC 304-CR-18"], "wf-s6-sbc"); time.sleep(1)
    shot("wf-S6a"); dump("wf-S6a")
    waffle_design("wf-s6b"); time.sleep(4); waffle_capture("wf-S6b")
    # S7: ECP chip, topping 50 -> 40 - topping row fails too
    scroll_top(6); tap_text(["ECP 203"], "wf-s7-ecp"); time.sleep(1)
    log.append(("wf_s7_ts40", waffle_set("سمك الطبقة العلوية", "40", "wf-s7-set"))); time.sleep(1)
    shot("wf-S7a"); dump("wf-S7a")
    waffle_design("wf-s7b"); time.sleep(4); waffle_capture("wf-S7b")
    # S8: topping back 50, rib height 300 -> 350 - shear withheld
    log.append(("wf_s8_ts50", waffle_set("سمك الطبقة العلوية", "50", "wf-s8-ts"))); time.sleep(1)
    log.append(("wf_s8_h350", waffle_set("ارتفاع العصب أسفل الطبقة العلوية", "350", "wf-s8-h"))); time.sleep(1)
    shot("wf-S8a"); dump("wf-S8a")
    waffle_design("wf-s8b"); time.sleep(4); waffle_capture("wf-S8b")
    # S9: rib height back 300, confirm S2; clear-span chip with empty support width; then width 250
    log.append(("wf_s9_h300", waffle_set("ارتفاع العصب أسفل الطبقة العلوية", "300", "wf-s9-h"))); time.sleep(1)
    waffle_design("wf-s9-confirm"); time.sleep(4); waffle_capture("wf-S9-confirm")
    scroll_top(6); tap_text(["البحر صافٍ، استخدم عرض الارتكاز"], "wf-s9-clear"); time.sleep(1)
    shot("wf-S9a"); dump("wf-S9a")
    waffle_design("wf-s9b"); time.sleep(4); waffle_capture("wf-S9b")
    log.append(("wf_s9_width250", waffle_set("من كل جانب", "250", "wf-s9-w"))); time.sleep(1)
    shot("wf-S9c-empty"); dump("wf-S9c-empty")
    waffle_design("wf-s9c"); time.sleep(4); waffle_capture("wf-S9c")
    waffle_pdf("wf-S9")
    # S10: centre-to-centre, clear width, Lx 5000, Ly 6250, h 250 - the passing shear case
    scroll_top(6); tap_text(["البحر بين المحاور"], "wf-s10-ctr"); time.sleep(1)
    log.append(("wf_s10_wclear", waffle_set("من كل جانب", "", "wf-s10-w"))); time.sleep(1)
    log.append(("wf_s10_lx", waffle_set("البحر X (مم)", "5000", "wf-s10-lx"))); time.sleep(1)
    log.append(("wf_s10_ly", waffle_set("البحر Y (مم)", "6250", "wf-s10-ly"))); time.sleep(1)
    log.append(("wf_s10_h250", waffle_set("ارتفاع العصب أسفل الطبقة العلوية", "250", "wf-s10-h"))); time.sleep(1)
    shot("wf-S10a"); dump("wf-S10a")
    waffle_design("wf-s10b"); time.sleep(4); waffle_capture("wf-S10b")
    open(f"{out}/wf-logcat.txt", "wb").write(adb("logcat", "-d", "-t", "500").stdout)

def dropdown_set(label_frag, option_frag, name):
    """Open the ExposedDropdown at the label containing label_frag and pick the option containing option_frag."""
    scroll_to_anchor(["إعدادات"], name + "-top")
    for attempt in range(14):
        x = dump(name)
        ns = nodes(x)
        lab = None
        for t, b in ns:
            if label_frag in t and b[2] > b[0] and b[3] > b[1]:
                lab = b; break
        if lab:
            lcy = (lab[1] + lab[3]) // 2
            tgt = None
            for t, b in edit_nodes(x):
                if b[1] - 60 <= lcy <= b[3] + 60:
                    d = abs(((b[1] + b[3]) // 2) - lcy)
                    if tgt is None or d < tgt[0]: tgt = (d, b)
            b = (tgt or (0, lab))[1]
            adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1.5)
            hit = False
            for _ in range(3):
                x2 = dump(name + "-opt")
                for t, b2 in nodes(x2):
                    if option_frag in t and b2[2] > b2[0] and b2[3] > b2[1]:
                        adb("shell", "input", "tap", str((b2[0]+b2[2])//2), str((b2[1]+b2[3])//2)); time.sleep(1.5); hit = True; break
                if hit: break
                time.sleep(1)
            x3 = dump(name + "-v")
            return hit and (option_frag in x3)
        scroll_up_half(1)
    return False
def chip_set(code, name):
    """Tap a design-code chip. The chips sit at the page TOP: scroll there first (a mid-form tap finds nothing and the
    code silently stays on ECP - bS sec5 ran on ECP this way). Frags must be unique to the chip row: 'ACI' also
    matches the results card text '(SBC 304/ACI conversion)', so a card tap logged ok while the chip never changed
    (bH sec5). Verifies the chip row (which always carries 'ECP 203-2025') is on screen before tapping."""
    frags = {"SBC": ["304-CR"], "ACI": ["318M"], "ECP": ["203-2025"]}[code]
    ok = False
    for _ in range(4):
        scroll_top(4); time.sleep(1)
        if "203-2025" in dump(name + "-row"):
            ok = tap_text(frags, name, exact=False); break
    log.append((name + "_chip", ok)); time.sleep(1)
    return ok
def hordi_capture(tag):
    """Frames from the form top down PAST the result card: keep scrolling until the verdict banner/status block is in
    a dump (or 12 frames), so the results are always captured, not just the form (bR run stopped one scroll short)."""
    scroll_to_anchor(["خواص المواد", "إعدادات"], tag + "-anchor"); time.sleep(1)
    verdict = ["الحالة", "INCOMPLETE", "غير مكتمل", "آمن", "FAIL", "لا يصلح", "النتيجة"]
    shot(tag + "-F0"); x = dump(tag + "-F0")
    k = 1; past = 0
    while k < 15:
        if any(v in x for v in verdict):
            past += 1
            if past > 3: break  # 3 frames PAST the banner: the ResultDataCard rows with the numbers sit below it
        scroll_up(1); shot(tag + "-F" + str(k)); x = dump(tag + "-F" + str(k)); k += 1
def hordi_block():
    """Hordi slab per hordi-device-run-script-c43e5d12 (A1 + 2a-2j + joist bar sizes + plain bars + SBC/ACI + PDF + drawing path). Executes and captures; numbers verified at frame review."""
    restart_app(); dismiss_not_responding()
    tap_text(["ليس الآن"], "hordi-donate"); time.sleep(1)
    tap_text(["التصميم"], "hordi-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(8):
        if tap_text(["بلاطة هوردي"], "hordi-find"): ok = True; break
        scroll_up(2)
    log.append(("hordi_open", ok)); time.sleep(2)
    shot("hordi-0-open"); dump("hordi-0-open")
    tap_text(["ECP"], "hordi-0-ecp"); time.sleep(1)
    scroll_top(4)
    waffle_design("hordi-0-nocover"); time.sleep(3)
    shot("hordi-0-nocover"); dump("hordi-0-nocover")
    log.append(("hordi_a1_cover", waffle_set("الغطاء الفعلي", "25", "hordi-a1-cover")))
    log.append(("hordi_a1_bond", dropdown_set("نوع سطح السيخ", "مضلع", "hordi-a1-bond")))
    log.append(("hordi_a1_support", dropdown_set("حالة الارتكاز", "بسيط الارتكاز", "hordi-a1-support")))
    log.append(("hordi_a1_loading", dropdown_set("الأحمال / العناصر المحمولة", "أحمال عادية", "hordi-a1-loading")))
    waffle_design("hordi-a1"); time.sleep(4); hordi_capture("hordi-a1")
    # 2h re-baseline: A1 inputs only (no failing input persisted), bond unknown -> expect INCOMPLETE not FAIL
    log.append(("hordi_2h_bond", dropdown_set("نوع سطح السيخ", "غير محدد", "hordi-2h-bond")))
    log.append(("hordi_2h_design", waffle_design("hordi-2h"))); time.sleep(4); hordi_capture("hordi-2h")
    log.append(("hordi_2h_restore_bond", dropdown_set("نوع سطح السيخ", "مضلع", "hordi-2h-bond-restore")))
    if not os.path.exists("tools/ci/HORDI_SHORT"):
        log.append(("hordi_2a_moment40", waffle_set("العزم", "40", "hordi-2a-m"))); log.append(("hordi_2a_design", waffle_design("hordi-2a"))); time.sleep(4); hordi_capture("hordi-2a")
        log.append(("hordi_2b_moment12", waffle_set("العزم", "12", "hordi-2b-m"))); log.append(("hordi_2b_design", waffle_design("hordi-2b"))); time.sleep(4); hordi_capture("hordi-2b")
        log.append(("hordi_2c_moment10", waffle_set("العزم", "10", "hordi-2c-m"))); log.append(("hordi_2c_span4200", waffle_set("البحر الصافي", "4200", "hordi-2c-s")))
        log.append(("hordi_2c_design", waffle_design("hordi-2c"))); time.sleep(4); hordi_capture("hordi-2c")
        log.append(("hordi_2d_span4000", waffle_set("البحر الصافي", "4000", "hordi-2d-s"))); log.append(("hordi_2d_shear40", waffle_set("القص", "40", "hordi-2d-v")))
        log.append(("hordi_2d_design", waffle_design("hordi-2d"))); time.sleep(4); hordi_capture("hordi-2d")
        log.append(("hordi_2e_shear10", waffle_set("القص", "10", "hordi-2e-v"))); log.append(("hordi_2e_span4800", waffle_set("البحر الصافي", "4800", "hordi-2e-s")))
        log.append(("hordi_2e_support", dropdown_set("حالة الارتكاز", "مستمر من الطرفين", "hordi-2e-sup")))
        log.append(("hordi_2e_design", waffle_design("hordi-2e"))); time.sleep(4); hordi_capture("hordi-2e")
        log.append(("hordi_2f_support", dropdown_set("حالة الارتكاز", "بسيط الارتكاز", "hordi-2f-sup"))); log.append(("hordi_2f_span4000", waffle_set("البحر الصافي", "4000", "hordi-2f-s", top=True)))
        log.append(("hordi_2f_spacing600", waffle_set("المسافة بين الأعصاب", "600", "hordi-2f-sp", top=True)))
        log.append(("hordi_2f_design", waffle_design("hordi-2f"))); time.sleep(4); hordi_capture("hordi-2f")
        log.append(("hordi_2g_width200", waffle_set("عرض الضلع", "200", "hordi-2g-w", top=True))); log.append(("hordi_2g_spacing400", waffle_set("المسافة بين الأعصاب", "400", "hordi-2g-sp", top=True))); log.append(("hordi_2g_span4800", waffle_set("البحر الصافي", "4800", "hordi-2g-s", top=True)))
        log.append(("hordi_2g_design", waffle_design("hordi-2g"))); time.sleep(4); hordi_capture("hordi-2g")
        dropdown_set("نوع سطح السيخ", "مضلع", "hordi-2i-bond"); log.append(("hordi_2i_width90", waffle_set("عرض الضلع", "90", "hordi-2i-w", top=True)))
        shot("hordi-2i-afterset"); dump("hordi-2i-afterset")  # field + any inline error after the 90 attempt, before design
        log.append(("hordi_2i_design", waffle_design("hordi-2i"))); time.sleep(3); shot("hordi-2i"); dump("hordi-2i")
        log.append(("hordi_2j_width150", waffle_set("عرض الضلع", "150", "hordi-2j-w", top=True))); log.append(("hordi_2j_spacing500", waffle_set("المسافة بين الأعصاب", "500", "hordi-2j-sp", top=True))); log.append(("hordi_2j_span4000", waffle_set("البحر الصافي", "4000", "hordi-2j-s", top=True)))
        log.append(("hordi_2j_thick300", waffle_set("السمك الكلي", "300", "hordi-2j-t", top=True)))
        log.append(("hordi_2j_design", waffle_design("hordi-2j"))); time.sleep(4); hordi_capture("hordi-2j")
    log.append(("hordi_3_thick250", waffle_set("السمك الكلي", "250", "hordi-3-t")))
    log.append(("hordi_s3_link", waffle_set("قطر الكانة", "10", "hordi-3-link")))
    log.append(("hordi_s3_main", waffle_set("قطر السيخ الرئيسي", "16", "hordi-3-main")))
    scroll_to_anchor(["نسبة الاستغلال", "رسم التسليح"], "hordi-3-cardpre"); dump("hordi-3-cardpre")  # stale-check: card state after edits, BEFORE the design tap
    log.append(("hordi_3_design", waffle_design("hordi-3"))); time.sleep(4); hordi_capture("hordi-3"); waffle_pdf("hordi-3")
    log.append(("hordi_3b_linkclr", waffle_set("قطر الكانة", "", "hordi-3b-link"))); log.append(("hordi_3b_mainclr", waffle_set("قطر السيخ الرئيسي", "", "hordi-3b-main")))
    log.append(("hordi_3b_design", waffle_design("hordi-3b"))); time.sleep(4); hordi_capture("hordi-3b")
    log.append(("hordi_4_fcu25", waffle_set("مقاومة الخرسانة", "25", "hordi-4-fcu"))); log.append(("hordi_4_fy240", waffle_set("إجهاد الخضوع", "240", "hordi-4-fy")))
    log.append(("hordi_4_bondplain", dropdown_set("نوع سطح السيخ", "أملس", "hordi-4-bond"))); log.append(("hordi_4_span3000", waffle_set("البحر الصافي", "3000", "hordi-4-s")))
    scroll_to_anchor(["نسبة الاستغلال", "رسم التسليح"], "hordi-4-cardpre"); dump("hordi-4-cardpre")  # stale-check before design
    log.append(("hordi_4_design", waffle_design("hordi-4"))); time.sleep(4); hordi_capture("hordi-4"); waffle_pdf("hordi-4")
    log.append(("hordi_5_fcu30", waffle_set("مقاومة الخرسانة", "30", "hordi-5-fcu"))); log.append(("hordi_5_fy400", waffle_set("إجهاد الخضوع", "400", "hordi-5-fy")))
    log.append(("hordi_5_span4000", waffle_set("البحر الصافي", "4000", "hordi-5-s"))); log.append(("hordi_5_bond", dropdown_set("نوع سطح السيخ", "مضلع", "hordi-5-bond")))
    chip_set("SBC", "hordi-5-sbc"); waffle_design("hordi-5-sbc-d"); time.sleep(4); hordi_capture("hordi-5-sbc")
    chip_set("ACI", "hordi-5-aci"); waffle_design("hordi-5-aci-d"); time.sleep(4); hordi_capture("hordi-5-aci")
    chip_set("ECP", "hordi-5-ecp")
    waffle_design("hordi-6"); time.sleep(4)
    x6 = dump("hordi-6-afterdesign")
    hordi_capture("hordi-6res")
    import os as _os
    for _i in range(15):
        _p = f"{out}/hordi-6res-F{_i}.xml"
        if _os.path.exists(_p): x6 += open(_p).read()
    log.append(("hordi-6_results", any(v in x6 for v in ["الحالة", "INCOMPLETE", "غير مكتمل", "النتيجة"])))
    waffle_pdf("hordi-6")
    waffle_set("قطر الكانة", "8", "hordi-7-link"); waffle_set("قطر السيخ الرئيسي", "12", "hordi-7-main")
    waffle_set("عدد الأسياخ بالعصب", "2", "hordi-7-count"); waffle_set("عرض الشفة الفعال", "500", "hordi-7-fl")
    waffle_design("hordi-7"); time.sleep(4); hordi_capture("hordi-7")
    # measured-ratio overload with PDF: span 4000, shear 40 -> expect FAIL with a real ratio (176.6% in bH4)
    log.append(("hordi_2d_span4000", waffle_set("البحر الصافي", "4000", "hordi-2d-s"))); log.append(("hordi_2d_shear40", waffle_set("القص", "40", "hordi-2d-v")))
    log.append(("hordi_2d_design", waffle_design("hordi-2d"))); time.sleep(4); hordi_capture("hordi-2d"); waffle_pdf("hordi-2d")
    open(f"{out}/hordi-logcat.txt", "wb").write(adb("logcat", "-d", "-t", "500").stdout)
def beam_supports_block():
    """Beam support symbols (9aa8df7c): per support type, design, DXF export from the drawing card, pull the DXF per case. Entity check runs offline."""
    restart_app(); dismiss_not_responding()
    tap_text(["ليس الآن"], "bsup-donate"); time.sleep(1)
    tap_text(["التصميم"], "bsup-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(6):
        if tap_text(["كمر"], "bsup-find"): ok = True; break
        scroll_up(2)
    log.append(("bsup_open", ok)); time.sleep(2)
    cases = (("hh", "مفصلي - مفصلي"), ("rh", "متدحرج - مفصلي"), ("fh", "تثبيت - مفصلي"), ("ff", "تثبيت - تثبيت"), ("ct", "كابولي"))
    if os.path.exists("tools/ci/BEAM_CASES"):
        _only = open("tools/ci/BEAM_CASES").read().split()
        cases = tuple(c for c in cases if c[0] in _only)
    for key, label in cases:
        scroll_top(4)
        log.append(("bsup_%s_set" % key, dropdown_set("نوع الركيزة", label, "bsup-" + key + "-sel")))
        if os.path.exists("tools/ci/BEAM_LIGHT"):
            log.append(("bsup_%s_light_span" % key, waffle_set("الطول الفعال", "2.0", "bsup-" + key + "-span")))
            log.append(("bsup_%s_light_dead" % key, waffle_set("الحمل الميت", "3", "bsup-" + key + "-dead")))
            log.append(("bsup_%s_light_live" % key, waffle_set("الحمل الحي", "2", "bsup-" + key + "-live")))
        scroll_top(4); done = False
        for _ in range(8):
            if tap_text(["تصميم الكمرة الآن"], "bsup-" + key + "-calc"): done = True; break
            scroll_up(2)
        log.append(("bsup_%s_calc" % key, done)); time.sleep(5)
        got = False
        for _ in range(14):
            if tap_text(["DXF"], "bsup-" + key + "-dxf", exact=True): got = True; break
            scroll_up(1)
        log.append(("bsup_%s_dxf_tap" % key, got)); time.sleep(10)
        shot("bsup-" + key + "-calc-result"); dump("bsup-" + key + "-calc-result")
        shot("bsup-" + key + "-after"); dump("bsup-" + key + "-after")
        ls = adb("shell", "run-as", pkg, "find", ".", "-name", "*.dxf").stdout.decode("utf8", "ignore")
        ls += adb("shell", "find", f"/sdcard/Android/data/{pkg}", "/sdcard/Download", "/sdcard/Documents", "-name", "*.dxf").stdout.decode("utf8", "ignore")
        open(f"{out}/bsup-{key}-dxf-list.txt", "w").write(ls)
        for pth in [x.strip() for x in ls.split("\n") if x.strip().endswith(".dxf")]:
            if pth.startswith("./"):
                data = adb("shell", "run-as", pkg, "cat", pth).stdout
                open(f"{out}/bsup-{key}-" + os.path.basename(pth), "wb").write(data)
                adb("shell", "run-as", pkg, "rm", pth)
            else:
                subprocess.run(["adb", "pull", pth, f"{out}/bsup-{key}-" + os.path.basename(pth)], capture_output=True)
                adb("shell", "rm", pth)
        scroll_top(4)
def rtl_strip(tag, rtl=False):
    """Capture the tab strip: frame + dump, then two horizontal swipes along the selected tab row (strip end), frame + dump each."""
    shot(tag); x = dump(tag)
    ys = []
    try:
        r = ET.fromstring(x)
        for n in r.iter("node"):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
            if m and n.get("selected") == "true" and int(m.group(4)) < 2000 and int(m.group(2)) > 200:
                ys.append((int(m.group(2)) + int(m.group(4))) // 2)
    except Exception: pass
    if ys:
        y = str(ys[0])
        for k in range(2):
            adb("shell", "input", "swipe", *(("150", y, "900", y, "300") if rtl else ("900", y, "150", y, "300"))); time.sleep(1)
            shot(tag + "-sw" + str(k)); dump(tag + "-sw" + str(k))
        for k in range(3):
            adb("shell", "input", "swipe", *(("900", y, "150", y, "300") if rtl else ("150", y, "900", y, "300"))); time.sleep(0.6)
    log.append((tag + "_selected_row_y", ys[:1]))
def rtl_set_language(loc, lang_label):
    """Open Settings, tap the language radio (row label + its radio at the row edge), wait for the activity restart."""
    tap_text(["Settings", "الإعدادات"], "rtl-%s-settings" % loc); time.sleep(2)
    ok = False
    for _ in range(14):
        x = dump("rtl-%s-langfind" % loc)
        nn = nodes(x)
        hit = [b for t, b in nn if t.split("|")[0].strip() == lang_label and b[2] > b[0] and b[3] > b[1]]
        if hit:
            b = hit[0]
            adb("shell", "input", "tap", "934", str((b[1] + b[3]) // 2 + 30)); ok = True; break
        scroll_up(1)
    time.sleep(8); dismiss_not_responding(); shot("rtl-%s-after-lang" % loc); dump("rtl-%s-after-lang" % loc)
    return ok
def rtl_tap_tabs(tag, y, limit=8):
    """Tap each labelled node in the tab-row band around y (sub-tab content may expose a second tab row), frame + dump each."""
    x = dump(tag + "-band")
    cands = []
    for t, b in nodes(x):
        txt = t.split("|")[0].strip()
        if txt and b[2] > b[0] and abs((b[1] + b[3]) // 2 - y) < 40 and (b[2] - b[0]) < 700: cands.append((b[0], txt, b))
    for k, (_, txt, b) in enumerate(sorted(cands)[:limit]):
        adb("shell", "input", "tap", str((b[0] + b[2]) // 2), str((b[1] + b[3]) // 2)); time.sleep(2)
        shot("%s-t%d" % (tag, k)); dump("%s-t%d" % (tag, k))
    log.append((tag + "_tabs_tapped", min(len(cands), limit)))
def rtl_block():
    """RTL tab-language sweep v4: Steel Tables, Frame Analysis (tap each tab), Quick Tools, Quality Engineer; ar then en."""
    for loc, lang_label, design, tools, pages in (
            ("ar", "العربية", "التصميم", "صندوق الأدوات",
             (("p6-steeltables", "tools", "جداول الحديد"), ("p1-frame", "design", "تحليل الإطارات"), ("p3-quick", "design", "أدوات سريعة"), ("p7-quality", "design", "مهندس الجودة"))),
            ("en", "English", "Design Hub", "Toolbox",
             (("p6-steeltables", "tools", "Steel Tables"), ("p1-frame", "design", "Frame Analysis"), ("p3-quick", "design", "Quick Tools"), ("p7-quality", "design", "Quality Engineer")))):
        restart_app(); dismiss_not_responding()
        tap_text(["ليس الآن", "Not now"], "rtl-donate"); time.sleep(1)
        log.append(("rtl_%s_lang" % loc, rtl_set_language(loc, lang_label)))
        for tag, tab, label in pages:
            opened = False
            for tb in (tab, "tools" if tab == "design" else "design"):
                restart_app(); dismiss_not_responding(); tap_text(["ليس الآن", "Not now"], "rtl-donate-" + tag); time.sleep(1)
                tap_text([design if tb == "design" else tools], "rtl-%s-%s-tab" % (loc, tag), exact=True); time.sleep(2)
                if find_tap([label], "rtl-%s-%s" % (loc, tag), passes=1, steps=16): opened = True; break
            log.append(("rtl_%s_%s_open" % (loc, tag), opened)); time.sleep(3)
            rtl_strip("rtl-%s-%s" % (loc, tag), rtl=(loc == "ar"))
            x = dump("rtl-%s-%s-full" % (loc, tag))
            ys = []
            try:
                for n in ET.fromstring(x).iter("node"):
                    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
                    if m and n.get("selected") == "true" and int(m.group(4)) < 2000 and int(m.group(2)) > 200: ys.append((int(m.group(2)) + int(m.group(4))) // 2)
            except Exception: pass
            if ys: rtl_tap_tabs("rtl-%s-%s" % (loc, tag), ys[0])
def rtl2_block():
    """RTL v5: Settings, Advanced Design title, toolbox tiles (strip + tabs), More Modules, 2D Plan, beam drawing chips; ar then en."""
    for loc, lang_label, design, tools, more, plan, pages in (
            ("ar", "العربية", "التصميم", "صندوق الأدوات", "وحدات إضافية", "مخطط 2D",
             (("p2-advanced", "design", "التصميم المتقدم"), ("q1-sitelayout", "tools", "تخطيط الموقع"), ("q2-siteinv", "tools", "مخزن الموقع"),
              ("q3-concmix", "tools", "خلطة الخرسانة"), ("q4-wind", "tools", "أحمال الرياح"))),
            ("en", "English", "Design Hub", "Toolbox", "More Modules", "2D Plan",
             (("p2-advanced", "design", "Advanced Design"), ("q1-sitelayout", "tools", "Site Layout"), ("q2-siteinv", "tools", "Site Inventory"),
              ("q3-concmix", "tools", "Concrete Mix"), ("q4-wind", "tools", "Wind Load")))):
        restart_app(); dismiss_not_responding()
        tap_text(["ليس الآن", "Not now"], "rtl-donate"); time.sleep(1)
        log.append(("rtl2_%s_lang" % loc, rtl_set_language(loc, lang_label)))
        for k in range(4):
            shot("rtl2-%s-settings-%d" % (loc, k)); dump("rtl2-%s-settings-%d" % (loc, k)); scroll_up(1) if False else adb("shell", "input", "swipe", "540", "1700", "540", "700", "300"); time.sleep(1)
        for tag, tab, label in pages:
            opened = False
            for tb in (tab, "tools" if tab == "design" else "design"):
                restart_app(); dismiss_not_responding(); tap_text(["ليس الآن", "Not now"], "rtl2-donate-" + tag); time.sleep(1)
                tap_text([design if tb == "design" else tools], "rtl2-%s-%s-tab" % (loc, tag), exact=True); time.sleep(2)
                if find_tap([label], "rtl2-%s-%s" % (loc, tag), passes=1, steps=16): opened = True; break
            log.append(("rtl2_%s_%s_open" % (loc, tag), opened)); time.sleep(3)
            rtl_strip("rtl2-%s-%s" % (loc, tag), rtl=(loc == "ar"))
            x = dump("rtl2-%s-%s-full" % (loc, tag))
            ys = []
            try:
                for n in ET.fromstring(x).iter("node"):
                    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
                    if m and n.get("selected") == "true" and int(m.group(4)) < 2000 and int(m.group(2)) > 200: ys.append((int(m.group(2)) + int(m.group(4))) // 2)
            except Exception: pass
            if ys: rtl_tap_tabs("rtl2-%s-%s" % (loc, tag), ys[0])
        for tag, nav in (("more", more), ("plan2d", plan)):
            restart_app(); dismiss_not_responding(); tap_text(["ليس الآن", "Not now"], "rtl2-donate-" + tag); time.sleep(1)
            log.append(("rtl2_%s_%s_open" % (loc, tag), tap_text([nav], "rtl2-%s-%s-tab" % (loc, tag), exact=True))); time.sleep(3)
            rtl_strip("rtl2-%s-%s" % (loc, tag), rtl=(loc == "ar")); dump("rtl2-%s-%s-full" % (loc, tag))
        restart_app(); dismiss_not_responding(); tap_text(["ليس الآن", "Not now"], "rtl2-donate-beam"); time.sleep(1)
        log.append(("rtl2_%s_beam_open" % loc, tap_text(["كمر", "Beams"], "rtl2-%s-beam" % loc))); time.sleep(3)
        shot("rtl2-%s-beam-top" % loc); dump("rtl2-%s-beam-top" % loc)
        log.append(("rtl2_%s_beam_drawing_tab" % loc, tap_text(["رسم", "Drawing"], "rtl2-%s-beam-draw" % loc))); time.sleep(3)
        shot("rtl2-%s-beam-draw" % loc); dump("rtl2-%s-beam-draw" % loc)
        for k in range(4):
            adb("shell", "input", "swipe", "540", "1700", "540", "700", "300"); time.sleep(1)
            shot("rtl2-%s-beam-draw-s%d" % (loc, k)); dump("rtl2-%s-beam-draw-s%d" % (loc, k))
def reload_block():
    """Saved-design reload on the minified build: create project, save a beam design, force-stop, reopen,
    Master BBS must rebuild the bar schedule from the Gson-stored result (it swallows errors into an empty list)."""
    def fresh(tag):
        restart_app(); dismiss_not_responding(); tap_text(["ليس الآن", "Not now"], "rel-donate-" + tag); time.sleep(1)
    wm = adb("shell", "wm", "size").stdout.decode("utf8", "ignore")
    mm = re.search(r"(\d+)x(\d+)", wm); W, H = (int(mm.group(1)), int(mm.group(2))) if mm else (1080, 2400)
    fresh("proj")
    log.append(("rel_more_tab", tap_text(["وحدات إضافية"], "rel-more", exact=True))); time.sleep(2)
    log.append(("rel_projects_open", tap_text(["المشاريع"], "rel-proj-find"))); time.sleep(3)
    shot("rel-projects"); dump("rel-projects")
    fab = None
    for n in ET.fromstring(dump("rel-fab-scan")).iter("node"):
        mb = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if mb and n.get("clickable") == "true":
            l, t, r_, bt = [int(v) for v in mb.groups()]
            if 1500 < t < 2040 and 100 < (r_ - l) < 260 and (bt - t) > 100: fab = ((l + r_) // 2, (t + bt) // 2)
    if fab: adb("shell", "input", "tap", str(fab[0]), str(fab[1]))
    else: adb("shell", "input", "tap", "115", str(H - 480))
    time.sleep(2)
    x = dump("rel-create-dialog"); shot("rel-create-dialog")
    log.append(("rel_create_dialog", "إنشاء مشروع جديد" in x))
    ed = [b for t, b in nodes(x) if "اسم المشروع" in t]
    if ed:
        b = ed[0]; adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1)
        adb("shell", "input", "text", "RelProj"); time.sleep(1); adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1)
    log.append(("rel_create_tap", tap_text(["إنشاء"], "rel-create-btn", exact=True))); time.sleep(3)
    x = dump("rel-after-create"); shot("rel-after-create")
    log.append(("rel_project_listed", "RelProj" in x))
    fresh("beam")
    log.append(("rel_beam_open", tap_text(["كمر", "Beams"], "rel-beam"))); time.sleep(3)
    log.append(("rel_beam_calc", press_calc("rel-beam-calc"))); time.sleep(5)
    dump("rel-beam-pre"); shot("rel-beam-pre")
    saved_dlg = False
    scroll_top(4)
    for _ in range(10):
        if tap_text(["حفظ"], "rel-save-find", exact=True):
            x = dump("rel-save-dialog")
            if "خزنة المشاريع" in x: saved_dlg = True; break
        scroll_up(1)
    log.append(("rel_save_dialog", saved_dlg)); shot("rel-save-dialog")
    if saved_dlg:
        log.append(("rel_pick_project", tap_radio("RelProj", "rel-radio")))
        log.append(("rel_confirm_save", tap_text(["حفظ"], "rel-save-confirm", exact=True))); time.sleep(3)
    shot("rel-after-save"); dump("rel-after-save")
    # Beam schedules are intentionally empty in Master BBS, so the reload proof also saves a column design.
    fresh("col")
    log.append(("rel_col_open", tap_text(["الأعمدة"], "rel-col", exact=True))); time.sleep(3)
    log.append(("rel_col_calc", press_calc("rel-col-calc"))); time.sleep(5)
    dump("rel-col-pre"); shot("rel-col-pre")
    col_dlg = False
    scroll_top(4)
    for _ in range(10):
        if tap_text(["حفظ"], "rel-col-save-find", exact=True):
            x = dump("rel-col-save-dialog")
            if "خزنة المشاريع" in x: col_dlg = True; break
        scroll_up(1)
    log.append(("rel_col_save_dialog", col_dlg)); shot("rel-col-save-dialog")
    if col_dlg:
        log.append(("rel_col_pick_project", tap_radio("RelProj", "rel-col-radio")))
        log.append(("rel_col_confirm_save", tap_text(["حفظ"], "rel-col-save-confirm", exact=True))); time.sleep(3)
    shot("rel-col-after-save"); dump("rel-col-after-save")
    fresh("mbbs")
    log.append(("rel_tools_tab", tap_text(["صندوق الأدوات"], "rel-tools", exact=True))); time.sleep(2)
    log.append(("rel_boq_open", find_tap(["كميات الأعمال"], "rel-boq", passes=1, steps=16))); time.sleep(4)
    shot("rel-boq"); dump("rel-boq")
    log.append(("rel_boq_design_tab", tap_text(["حصر كميات التصميم"], "rel-boq-tab", exact=True))); time.sleep(3); shot("rel-boq-design"); dump("rel-boq-design")
    log.append(("rel_design_card_tap", tap_text(["B1"], "rel-card-find"))); time.sleep(3); shot("rel-card"); dump("rel-card")
    log.append(("rel_mbbs_tap", find_tap(["Master BBS"], "rel-mbbs-find", passes=1, steps=10))); time.sleep(5)
    x = dump("rel-mbbs"); shot("rel-mbbs")
    log.append(("rel_mbbs_no_data_text", "لا توجد بيانات تصميم" in x))
    log.append(("rel_mbbs_has_entries", "العدد" in x and "لا توجد بيانات تصميم" not in x))

def ssi_calc(tag):
    scroll_top(4)
    for _ in range(8):
        if tap_text(["حساب"], tag, exact=True): return True
        scroll_up(2)
    return False
def ssi_capture(tag):
    """R frames: result rows + notes + warnings; S frames: the sheet card (further down)."""
    scroll_top(6); time.sleep(2)
    for _ in range(14):
        x = dump(tag + "-probe")
        if "النتيجة النهائية" in x or "q_max" in x or "أدخل" in x: break
        scroll_up(1)
    for k in range(6):
        shot(tag + "-R" + str(k)); dump(tag + "-R" + str(k)); scroll_up(1)
    for k in range(6):
        shot(tag + "-S" + str(k)); dump(tag + "-S" + str(k)); scroll_up(1)
def ssi_block():
    """Soil-structure page Runs 1-8 per SSI-device-run-script-b5c6a935 (ssi-0006/0007/0008 build). Executes and captures; numbers verified at frame review."""
    restart_app(); dismiss_not_responding()
    tap_text(["ليس الآن"], "ssi-donate"); time.sleep(1)
    tap_text(["الرئيسية"], "ssi-home", exact=True); time.sleep(2)
    ok = find_tap(["تداخل التربة والمنشأ"], "ssi-find", passes=2, steps=30)
    log.append(("ssi_open", ok)); time.sleep(2)
    shot("ssi-open"); dump("ssi-open")
    def base():
        waffle_set("سماكة الأساس", "500", "ssi-base-t")
        waffle_set("الوزن النوعي", "18", "ssi-base-g")
        waffle_set("زاوية الاحتكاك", "30", "ssi-base-phi")
        waffle_set("مقاومة الخرسانة", "25", "ssi-base-fcu")
        waffle_set("إجهاد الخضوع", "360", "ssi-base-fy")
        waffle_set("عمق الدفن", "1500", "ssi-base-d")
        waffle_set("عرض العمود", "500", "ssi-base-cw")
        waffle_set("عمق العمود", "500", "ssi-base-cd")
    # Run 1: pass case
    base()
    waffle_set("طول الأساس", "3000", "ssi-r1-l"); waffle_set("عرض الأساس", "2000", "ssi-r1-b")
    waffle_set("حمل العمود", "1200", "ssi-r1-p"); waffle_set("العزم", "50", "ssi-r1-m")
    waffle_set("سعة التربة المسموحة", "300", "ssi-r1-q")
    waffle_set("القوة الأفقية", "", "ssi-r1-h"); waffle_set("تماسك التربة", "", "ssi-r1-c"); waffle_set("عمق المياه الجوفية", "", "ssi-r1-g")
    log.append(("ssi_r1_calc", ssi_calc("ssi-r1"))); time.sleep(4); ssi_capture("ssi-r1")
    # Run 2: qall -> 150
    waffle_set("سعة التربة المسموحة", "150", "ssi-r2-q")
    log.append(("ssi_r2_calc", ssi_calc("ssi-r2"))); time.sleep(4); ssi_capture("ssi-r2")
    # Run 3: qall 300, H 1000, then H cleared
    waffle_set("سعة التربة المسموحة", "300", "ssi-r3-q"); waffle_set("القوة الأفقية", "1000", "ssi-r3-h")
    log.append(("ssi_r3_calc", ssi_calc("ssi-r3"))); time.sleep(4); ssi_capture("ssi-r3")
    waffle_set("القوة الأفقية", "", "ssi-r3b-h")
    log.append(("ssi_r3b_calc", ssi_calc("ssi-r3b"))); time.sleep(4); ssi_capture("ssi-r3b")
    # Run 4: P 600, M 420 - partial contact
    waffle_set("حمل العمود", "600", "ssi-r4-p"); waffle_set("العزم", "420", "ssi-r4-m")
    log.append(("ssi_r4_calc", ssi_calc("ssi-r4"))); time.sleep(4); ssi_capture("ssi-r4")
    # Run 5: P 1200, M 600, qall 500 - boundary e = L/6; then M 601
    waffle_set("حمل العمود", "1200", "ssi-r5-p"); waffle_set("العزم", "600", "ssi-r5-m"); waffle_set("سعة التربة المسموحة", "500", "ssi-r5-q")
    log.append(("ssi_r5_calc", ssi_calc("ssi-r5"))); time.sleep(4); ssi_capture("ssi-r5")
    waffle_set("العزم", "601", "ssi-r5b-m")
    log.append(("ssi_r5b_calc", ssi_calc("ssi-r5b"))); time.sleep(4); ssi_capture("ssi-r5b")
    # Run 6: L 4000, M 50, qall 300; 6b: column 300 x 700
    waffle_set("طول الأساس", "4000", "ssi-r6-l"); waffle_set("العزم", "50", "ssi-r6-m"); waffle_set("سعة التربة المسموحة", "300", "ssi-r6-q")
    log.append(("ssi_r6_calc", ssi_calc("ssi-r6"))); time.sleep(4); ssi_capture("ssi-r6")
    waffle_set("عرض العمود", "300", "ssi-r6b-cw"); waffle_set("عمق العمود", "700", "ssi-r6b-cd")
    log.append(("ssi_r6b_calc", ssi_calc("ssi-r6b"))); time.sleep(4); ssi_capture("ssi-r6b")
    # Run 7: blank P error; P back; blank M allowed; abc cohesion error; cleared
    waffle_set("حمل العمود", "", "ssi-r7-p0")
    log.append(("ssi_r7_blankp", ssi_calc("ssi-r7a"))); time.sleep(3); shot("ssi-r7-blankP"); dump("ssi-r7-blankP")
    waffle_set("حمل العمود", "1200", "ssi-r7-p")
    log.append(("ssi_r7_pback", ssi_calc("ssi-r7b"))); time.sleep(3); ssi_capture("ssi-r7-pback")
    waffle_set("العزم", "", "ssi-r7-m0")
    log.append(("ssi_r7_blankm", ssi_calc("ssi-r7c"))); time.sleep(3); ssi_capture("ssi-r7-blankM")
    waffle_set("العزم", "50", "ssi-r7-m")
    waffle_set("تماسك التربة", "abc", "ssi-r7-cabc")
    log.append(("ssi_r7_abcc", ssi_calc("ssi-r7d"))); time.sleep(3); shot("ssi-r7-abcC"); dump("ssi-r7-abcC")
    waffle_set("تماسك التربة", "", "ssi-r7-c")
    log.append(("ssi_r7_cback", ssi_calc("ssi-r7e"))); time.sleep(3); ssi_capture("ssi-r7-cback")
    # Run 8: Run-1 inputs (L back to 3000), export PDF; qall 150 export; cohesion 25 + gwt 2 export
    waffle_set("طول الأساس", "3000", "ssi-r8-l")
    log.append(("ssi_r8_calc", ssi_calc("ssi-r8"))); time.sleep(4); ssi_capture("ssi-r8")
    for tag, prep in (("ssi-r8-pdf1", None), ("ssi-r8-pdf2", "q150"), ("ssi-r8-pdf3", "cg")):
        if prep == "q150":
            waffle_set("سعة التربة المسموحة", "150", "ssi-r8-q150"); ssi_calc("ssi-r8-q150-calc"); time.sleep(4)
        if prep == "cg":
            waffle_set("سعة التربة المسموحة", "300", "ssi-r8-q300")
            waffle_set("تماسك التربة", "25", "ssi-r8-c25"); waffle_set("عمق المياه الجوفية", "2", "ssi-r8-g2")
            ssi_calc("ssi-r8-cg-calc"); time.sleep(4)
        scroll_top(8); okp = False
        for _ in range(20):
            if tap_text(["تصدير تقرير PDF", "تصدير"], tag + "-find"): okp = True; break
            scroll_up(2)
        log.append((tag + "_tap", okp)); time.sleep(8); pdf_pages(tag)
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2); dismiss_not_responding()

def footing_block():
    """Footing only: open the isolated footing from the Design tab, design with defaults, sweep the result, export the PDF."""
    if not os.path.exists("tools/ci/ALLPAGES_ONLY"): adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)  # leave the Beam screen opened by the common prologue
    tap_text(["التصميم"], "ft-design", exact=True); scroll_top(3)
    ok = False
    for _ in range(6):
        if tap_text(["القواعد"], "ft-find", exact=True): ok = True; break
        scroll_up(2)
    log.append(("footing_open", ok)); time.sleep(2); shot("footing-open"); dump("footing-open")
    # Ps is a required, blank project input. First press with it blank must show the field error; then a demo value (800 kN) is typed.
    for _ in range(8):
        if tap_text(["تصميم القاعدة الآن"], "ft-calc-blank"): log.append(("footing_calc_blank_ps", True)); break
        scroll_up(2)
    else: log.append(("footing_calc_blank_ps", False))
    time.sleep(2); shot("footing-blank-ps"); dump("footing-blank-ps")
    log.append(("footing_type_ps_demo_800", edit_field("", "800", "ft-ps"))); time.sleep(1); shot("footing-ps-typed"); dump("footing-ps-typed")
    for _ in range(8):
        if tap_text(["تصميم القاعدة الآن"], "ft-calc-find"): log.append(("footing_calc", True)); break
        scroll_up(2)
    else: log.append(("footing_calc", False))
    time.sleep(4)
    for k in range(8):
        scroll_up(2); shot(f"footing-res-{k}"); dump(f"footing-res-{k}")
    # optional column starter inputs (blank case was captured above): fill the five fields, calculate again, sweep
    for lab, val, nm in (("قطر سيخ العمود", "16", "dia"), ("عدد أسياخ العمود", "8", "cnt"), ("قطر كانة العمود", "8", "tdia"), ("تباعد كانات العمود", "200", "tsp"), ("ارتفاع العمود", "3000", "hgt")):
        log.append(("footing_col_" + nm, fill_by_label(lab, val, "ft-col-" + nm)))
    for _ in range(8):
        if tap_text(["تصميم القاعدة الآن"], "ft-calc-find2"): log.append(("footing_calc2", True)); break
        scroll_up(2)
    else: log.append(("footing_calc2", False))
    time.sleep(4)
    for k in range(14):
        scroll_up(1); shot(f"footing-st-{k}"); dump(f"footing-st-{k}")
    for k in range(5):
        scroll_top(1); shot(f"footing-back-{k}"); dump(f"footing-back-{k}")
    for k in range(10):
        scroll_up(1); shot(f"footing-bot-{k}"); dump(f"footing-bot-{k}")
    pdf_ok = find_tap(["تقرير PDF"], "ft-pdf-find", passes=2, steps=24)
    log.append(("footing_pdf_tap", pdf_ok)); time.sleep(6)
    if not tap_text(["Got it", "حسنًا", "حسناً"], "ft-pdf-gotit"):
        wm = adb("shell", "wm", "size").stdout.decode(errors="ignore")
        mm = re.search(r"(\d+)x(\d+)", wm)
        if mm:
            adb("shell", "input", "tap", str(int(int(mm.group(1)) * 0.79)), str(int(int(mm.group(2)) * 0.27))); time.sleep(1.5)
    shot("footing-pdf"); dump("footing-pdf")
    for k in range(1, 5):
        adb("shell", "input", "swipe", "540", "1900", "540", "500", "400"); time.sleep(1)
        shot("footing-pdf-" + str(k))
    fl = adb("shell", "find", "/sdcard", "/data/user/0/" + pkg, "-name", "Footing_Report*.pdf").stdout.decode(errors="ignore").split()
    for k2, fp in enumerate(fl[:2]):
        open(f"{out}/footing-report-{k2}.pdf", "wb").write(adb("exec-out", "run-as", pkg, "cat", fp).stdout if fp.startswith("/data") else adb("exec-out", "cat", fp).stdout)
    open(f"{out}/footing-report-paths.txt", "w").write("\n".join(fl))
    open(f"{out}/footing-crash-log.txt", "wb").write(adb("logcat", "-b", "crash", "-d").stdout)
def edge_up(n=2):
    # Swipe at the left screen edge: the drawing canvas in the middle consumes vertical drags.
    for _ in range(n):
        adb("shell", "input", "swipe", "30", "1900", "30", "700", "300"); time.sleep(0.6)
def edge_top(n=4):
    for _ in range(n):
        adb("shell", "input", "swipe", "30", "700", "30", "1900", "300"); time.sleep(0.4)
def steel_up(n=2):
    # Steel page: swipe near the right edge (the left edge is not scrolling this page, the middle can be taken by the drawing).
    for _ in range(n):
        adb("shell", "input", "swipe", "1000", "1900", "1000", "700", "300"); time.sleep(0.6)
def steel_down(n=1):
    for _ in range(n):
        adb("shell", "input", "swipe", "1000", "700", "1000", "1900", "300"); time.sleep(0.4)
def steel_block():
    """Steel page: open it from the Design tab, sweep the warehouse inputs, analyse with the defaults, sweep results, export the PDF, then sweep the member design tab."""
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], "st-design", exact=True); edge_top(3)
    ok = False
    for _ in range(6):
        if tap_text(["المنشآت المعدنية"], "st-find"): ok = True; break
        scroll_up(2)
    log.append(("steel_open", ok)); time.sleep(3); shot("steel-open"); dump("steel-open")
    import os as _os
    _marker = "tools/ci/steel_code.txt"
    _steel_code = open(_marker).read().strip() if _os.path.exists(_marker) else "ACI"
    log.append(("steel_code_selected", _steel_code))
    if _steel_code == "ACI":
        ac = tap_text(["American Code"], "st-code-aci"); time.sleep(1.0)   # chip is at the top of the first screen
        log.append(("steel_code_american", ac)); shot("steel-code-american")
    # ECP: the Egyptian Code is the default selection, no chip tap
    for k in range(3):
        steel_up(2); shot(f"steel-in-{k}"); dump(f"steel-in-{k}")
    # Required footing input: allowable soil bearing 150 kN/m2 typed by the evidence run (a stated test value, not an app default).
    # Bracing inputs typed as stated test values (braced bays 1,5,10 and H = 40 kN per braced panel); the app has no defaults for H.
    # American Code selected so the AISC 360-10 (14th ed. Manual) D2 tension inputs appear; Fy 250, Fu 400, Ae 1500 are stated test values.
    for lab, val, nm in (("Brace Fy", "250", "st-fy"), ("Brace Fu", "400", "st-fu"), ("Brace net area", "1500", "st-ae")):
        if tap_text([lab], nm):
            adb("shell", "input", "text", val); time.sleep(0.8)
            adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.0)
        else: log.append(("steel_" + nm + "_missing", True))
    bb = tap_text(["Braced bays"], "st-bb")
    if bb:
        adb("shell", "input", "text", "1,5,10"); time.sleep(0.8)
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.0)
    hl = tap_text(["Lateral load H"], "st-hl")
    if hl:
        adb("shell", "input", "text", "40"); time.sleep(0.8)
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.0)
    shot("steel-bracing-typed"); dump("steel-bracing-typed")
    log.append(("steel_bracing_typed", bool(bb) and bool(hl)))
    soil = tap_text(["Allowable soil bearing"], "st-soil")
    if soil:
        adb("shell", "input", "text", "150"); time.sleep(0.8)
        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.0)
        shot("steel-soil-typed"); dump("steel-soil-typed")
    log.append(("steel_soil_typed", soil))
    for _ in range(8):
        if tap_text(["تحليل الهنجر"], "st-calc-find"): log.append(("steel_calc", True)); break
        steel_up(2)
    else: log.append(("steel_calc", False))
    time.sleep(8)
    for k in range(26):
        shot(f"steel-res-{k}"); dump(f"steel-res-{k}")
        adb("shell", "input", "swipe", "1000", "1700", "1000", "1000", "300"); time.sleep(0.7)
    pdf_ok = False
    for _ in range(14):
        if tap_text(["إنشاء تقرير PDF"], "st-pdf-find"): pdf_ok = True; break
        steel_down(1)
    log.append(("steel_pdf_tap", pdf_ok)); time.sleep(2); shot("steel-pdf-dialog"); dump("steel-pdf-dialog")
    log.append(("steel_export_now", tap_text(["تصدير الآن"], "st-export-now"))); time.sleep(8)
    if not tap_text(["Got it", "حسنًا", "حسناً"], "st-pdf-gotit"):
        wm = adb("shell", "wm", "size").stdout.decode(errors="ignore")
        mm = re.search(r"(\d+)x(\d+)", wm)
        if mm:
            adb("shell", "input", "tap", str(int(int(mm.group(1)) * 0.79)), str(int(int(mm.group(2)) * 0.27))); time.sleep(1.5)
    shot("steel-pdf"); dump("steel-pdf")
    for k in range(1, 6):
        adb("shell", "input", "swipe", "540", "1900", "540", "500", "400"); time.sleep(1)
        shot("steel-pdf-" + str(k))
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2)
    # Member design tab
    edge_top(8)
    log.append(("steel_member_tab", tap_text(["تصميم القطاعات"], "st-member-tab"))); time.sleep(3)
    for k in range(6):
        shot(f"steel-member-{k}"); dump(f"steel-member-{k}"); steel_up(2)
    open(f"{out}/steel-crash-log.txt", "wb").write(adb("logcat", "-b", "crash", "-d").stdout)
# Guard: exactly one *_ONLY marker may exist, else the launch runs the wrong page.
_markers = [m for m in ("STEEL_ONLY", "EXPORT_ONLY", "CALCPAGES_ONLY", "FOOTING_ONLY", "STAIR_ONLY", "ALLPAGES_ONLY") if os.path.exists("tools/ci/" + m)]
print("LAUNCH MARKERS:", _markers)
if len(_markers) > 1:
    sys.exit("more than one launch marker present: " + ",".join(_markers))
if os.path.exists("tools/ci/STEEL_ONLY"):
    try:
        steel_block()
    except Exception as e:
        log.append(("steel_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
def find_tap(words, name, passes=2, steps=24, exact=False):
    """Robust search: from the top, small scroll steps, tap the first node matching `words`; second pass restarts from the top."""
    for ps in range(passes):
        scroll_top(8)
        for _ in range(steps):
            if tap_text(words, name, exact=exact): return True
            scroll_up(1)
    return False
def fill_hordi_cover():
    scroll_top(8)
    for _ in range(12):
        for t, b in nodes(dump("hordi-cover-find")):
            if "Actual cover" in t and "Error" not in t and b[2] > b[0] and b[3] > b[1]:
                adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1)
                adb("shell", "input", "text", "25"); time.sleep(1)
                if b"mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
                    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(0.8)
                shot("hordi-cover-typed")
                return True
        scroll_up(1)
    return False

def fill_by_label(label, value, name):
    """Scroll from the top until a node text contains `label`, tap it, type `value` (for blank optional fields); two passes, verified."""
    for ps in range(2):
        scroll_top(8)
        for _ in range(18):
            for t, b in nodes(dump(name)):
                if label in t and b[2] > b[0] and b[3] > b[1] and b[1] > 250 and b[3] < 1900:
                    adb("shell", "input", "tap", str((b[0]+b[2])//2), str((b[1]+b[3])//2)); time.sleep(1)
                    adb("shell", "input", "text", value); time.sleep(1)
                    if b"mInputShown=true" in adb("shell", "dumpsys", "input_method").stdout:
                        adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(0.8)
                    return True
            scroll_up(1)
    return False

def sweep(prefix, n=5):
    """Capture, scroll, repeat; stop when two screens in a row are identical (bottom reached). n is the cap."""
    prev = None
    for k in range(n):
        shot(f"{prefix}-{k}"); dump(f"{prefix}-{k}")
        cur = open(f"{out}/{prefix}-{k}.png", "rb").read()
        if cur == prev: break
        prev = cur
        scroll_up(2)
if os.path.exists("tools/ci/EXPORT_ONLY") or os.path.exists("tools/ci/ALLPAGES_ONLY"):
    # PDF and DXF export proof for the priority pages: open, calculate, tap the export, capture, restart between pages.
    pages = [
        ("الكمرات", "ex-beam", ["تصميم الكمرة الآن", "تحليل وحساب", "احسب"]),
        ("الأعمدة", "ex-col", ["تصميم العمود الآن", "تصميم العمود"]),
    ]
    if os.path.exists("tools/ci/ALLPAGES_ONLY"):
        # one batched launch for every page that has a drawing: calc, PDF report frames, DXF tap
        pages += [
            ("المصمتة", "ex-slab", ["تصميم البلاطة الآن"]),
            ("البلاطات المسطحة", "ex-fs", ["تصميم بلاطة مسطحة"]),
            ("بلاطة هوردي", "ex-hordi", ["تصميم البلاطة"]),
            ("القواعد الشداد", "ex-strap", ["تحليل وحساب"]),
            ("حوائط السند", "ex-rw", ["تحليل"]),
            ("الخزانات", "ex-tank", ["تصميم الخزان الآن"]),
            ("الخوازيق", "ex-pile", ["تصميم الأساسات العميقة"]),
            # result-page sweep only (no export buttons exercised): baselines for pages that had no frames yet
            ("حوائط القص", "ex-sw", ["تصميم حائط القص"]),
            ("الزلازل", "ex-seis", ["تحليل القص عند القاعدة"]),
            ("فتحات الحوائط", "ex-wo", ["تصميم", "احسب"]),
            ("المنشآت المعدنية", "ex-steel", ["تحليل الهنجر"]),
            ("تداخل التربة والمنشأ", "ex-ss", ["حساب"]),
        ]
    SWEEP_ONLY = ("ex-sw", "ex-seis", "ex-wo", "ex-steel", "ex-ss")
    # PAGES filter: tools/ci/PAGES holds comma-separated page prefixes (ex-beam, ex-strap, ...) and block names
    # (footing, combined, stair, pile, plan2d). Missing or empty file = everything.
    sel = set()
    if os.path.exists("tools/ci/PAGES"):
        sel = {w.strip() for w in open("tools/ci/PAGES").read().replace("\n", ",").split(",") if w.strip()}
    def want(name): return (not sel) or name in sel
    pages = [pg for pg in pages if want(pg[1])]
    for label, prefix, calc in pages:
        try:
            restart_app(); dismiss_not_responding()
            tap_text(["التصميم"], prefix + "-tab", exact=True); scroll_top(3)
            ok = False
            for n in range(1, 8):
                if tap_text([label], prefix + "-find"): ok = True; break
                scroll_top(3); scroll_up(n)
            if not ok and prefix == "ex-ss":
                # reachable only from the Home tab module list: switch to Home and search there
                tap_text(["الرئيسية"], prefix + "-hometab", exact=True); time.sleep(1)
                # the card sits far down the lazy list: full top-to-bottom search on the label and on 'التربة'
                ok = find_tap([label], prefix + "-find2", passes=2, steps=30)
            log.append((prefix + "_open", ok)); time.sleep(2)
            got = tap_text(calc, prefix + "-calc") or find_tap(calc, prefix + "-calc")
            log.append((prefix + "_calc", got)); time.sleep(3)
            if prefix == "ex-hordi":
                # first calculate shows the cover error; type the cover, calculate again
                log.append((prefix + "_cover", fill_hordi_cover()))
                log.append((prefix + "_calc2", find_tap(calc, prefix + "-calc2")))
                time.sleep(3)
            if prefix in SWEEP_ONLY:
                sweep(prefix + "-res", 10); continue
            for kind, words in (("pdf", ["تقرير PDF", "PDF Report", "Export PDF", "تصدير تقرير التصميم", "تصدير تقرير"]), ("dxf", ["DXF (AutoCAD)", "DXF"])):
                if kind == "dxf" and prefix in ("ex-fs", "ex-waffle", "ex-hordi"):
                    continue  # these three pages have no DXF button
                hit = find_tap(words, prefix + "-" + kind + "-find", passes=2, steps=26)
                log.append((prefix + "_" + kind + "_tap", hit)); time.sleep(6 if kind == "pdf" else 3)
                shot(prefix + "-" + kind + "-after"); dump(prefix + "-" + kind + "-after")
                if kind == "dxf":
                    # the 'No apps can perform this action' sheet dims the drawing: dismiss it and keep clean frames
                    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
                    shot(prefix + "-dxf-clean"); dump(prefix + "-dxf-clean")
                if kind == "pdf":
                    tap_text(["Got it", "حسنًا", "حسناً"], prefix + "-gotit")
                    adb("shell", "input", "swipe", "540", "700", "540", "1150", "400"); time.sleep(1)
                    shot(prefix + "-pdf-eq")
                    for k in range(1, 4):
                        adb("shell", "input", "swipe", "540", "1900", "540", "500", "400"); time.sleep(1)
                        shot(prefix + "-pdf-" + str(k))
                    for k in range(1, 4):
                        adb("shell", "input", "swipe", "540", "500", "540", "1900", "400"); time.sleep(1)
                    for k in range(1, 3):
                        adb("shell", "input", "swipe", "540", "500", "540", "1500", "400"); time.sleep(1)
                        shot(prefix + "-pdf-up" + str(k))
                if kind == "dxf" or "com.civileg.app.debug" not in dump(prefix + "-pdf-state"):
                    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(2); dismiss_not_responding()
                if kind == "dxf":
                    open(f"{out}/{prefix}-dxf-logcat.txt", "wb").write(adb("logcat", "-d", "-t", "300").stdout)
            if prefix == "ex-strap":
                # the sheet sits above the result tables: scroll the whole page and keep every frame
                scroll_top(8)
                for k in range(6):
                    scroll_up(1); shot(f"strap-sheet-{k}")
        except Exception as e:
            log.append((prefix + "_exception", repr(e)))
    if os.path.exists("tools/ci/ALLPAGES_ONLY"):
        if want("ex-waffle"):
            try:
                waffle_block()
            except Exception as e:
                log.append(("waffle_exception", repr(e)))
        if want("ssi"):
            try:
                ssi_block()
            except Exception as e:
                log.append(("ssi_exception", repr(e)))
        if want("beam-supports"):
            try:
                beam_supports_block()
            except Exception as e:
                log.append(("beam_supports_exception", repr(e)))
        if want("hordi"):
            try:
                hordi_block()
            except Exception as e:
                log.append(("hordi_exception", repr(e)))
        if want("rtl"):
            try:
                rtl_block()
            except Exception as e:
                log.append(("rtl_exception", repr(e)))
        if want("reload"):
            try:
                reload_block()
            except Exception as e:
                log.append(("reload_exception", repr(e)))
        if want("rtl2"):
            try:
                rtl2_block()
            except Exception as e:
                log.append(("rtl2_exception", repr(e)))
        for blk in (footing_block, combined_block, stair_block, pile_block):
            if not want(blk.__name__.replace("_block", "")): continue
            try:
                restart_app(); dismiss_not_responding(); blk()
            except Exception as e:
                log.append((blk.__name__ + "_exception", repr(e)))
        if want("stale"):
            for args in (("الخزانات", "tank", ["تصميم الخزان الآن"], False, "50.0", "60.0", "0"),
                         ("حوائط السند", "rw", ["تحليل"], True, "4.0", "5.0"),
                         ("القواعد الشداد", "strap", ["تحليل وحساب"], False, "1200", "1300"),
                         ("البلاطات المسطحة", "fs", ["تصميم بلاطة مسطحة"], False, "6.0", "6.5"),
                         ("المصمتة", "slab", ["تصميم البلاطة الآن"], True, "150", "170"),
                         ("الخوازيق", "pile", ["تصميم الأساسات العميقة"], False, "15", "18")):
                stale_block(*args)
        try:
            if not want("plan2d"): raise StopIteration
            restart_app(); dismiss_not_responding()
            log.append(("plan2d_open", tap_text(["مخطط 2D"], "plan2d-find")))
            time.sleep(3); sweep("plan2d", 4)
            plan2d_slice0()
        except StopIteration:
            pass
        except Exception as e:
            log.append(("plan2d_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
if os.path.exists("tools/ci/CALCPAGES_ONLY"):
    # Default-input calculation of the calculation pages whose standalone result lines were changed (alignment evidence).
    pages = [
        ("الكمرات", "cp-beam", ["تصميم الكمرة الآن", "تحليل وحساب", "احسب"]),
        ("الأعمدة", "cp-col", ["تصميم العمود الآن", "تصميم العمود", "تحليل وحساب", "احسب"]),
        ("البلاطات المسطحة", "cp-fs", ["تصميم بلاطة مسطحة"]),
        ("الخزانات", "cp-tank", ["تصميم الخزان الآن"]),
        ("حوائط السند", "cp-rw", ["تحليل"]),
        ("القواعد الشداد", "cp-strap", ["تحليل وحساب"]),
        ("الزلازل", "cp-seis", ["تحليل القص عند القاعدة"]),
        ("المصمتة", "cp-slab", ["تصميم البلاطة", "تصميم البلاطات", "تحليل وحساب", "احسب"]),
        ("المنشآت المعدنية", "cp-steel", ['تحليل الهنجر']),
        ("فتحات الحوائط", "cp-wo", ["تصميم", "احسب"]),
    ]
    for label, prefix, calc in pages:
        try:
            ensure_home()
            tap_text(["التصميم"], prefix + "-tab", exact=True); scroll_top(3)
            ok = False
            for n in range(1, 8):
                if tap_text([label], prefix + "-find"): ok = True; break
                scroll_top(3); scroll_up(n)  # restart from the top so a long fling cannot overshoot the item
            log.append((prefix + "_open", ok)); time.sleep(2)
            got = False
            for _ in range(5):
                if tap_text(calc, prefix + "-calc"): got = True; break
                scroll_up(2)
            log.append((prefix + "_calc", got)); time.sleep(3)
            sweep(prefix + "-res", 12)
        except Exception as e:
            log.append((prefix + "_exception", repr(e)))
    for blk in (footing_block, stair_block, pile_block):
        try:
            blk()
        except Exception as e:
            log.append((blk.__name__ + "_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
if os.path.exists("tools/ci/FOOTING_ONLY"):
    try:
        footing_block()
    except Exception as e:
        log.append(("footing_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
def canvas_box(name):
    """Largest text-less android.view.View of drawing-card size (the sheet canvas); returns bounds or None."""
    try: r = ET.fromstring(dump(name))
    except Exception: return None
    best = None
    for n in r.iter("node"):
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m: continue
        b = [int(v) for v in m.groups()]
        w, h = b[2]-b[0], b[3]-b[1]
        if n.get("class") == "android.view.View" and not (n.get("text") or "") and not (n.get("content-desc") or "") and w >= 800 and 400 <= h <= 1300 and b[1] >= 120 and b[3] <= 2300:
            if best is None or w*h > (best[2]-best[0])*(best[3]-best[1]): best = b
    return best
def pinch(cx, cy, d0, d1, name):
    """Two-finger pinch with sendevent (protocol B) on the touch device; returns True when a device was found."""
    ev = adb("shell", "getevent", "-pl").stdout.decode("utf8", "ignore")
    dev = None
    for blk in ev.split("add device"):
        if "ABS_MT_POSITION_X" in blk:
            mm = re.search(r"(/dev/input/event\d+)", blk)
            if mm: dev = mm.group(1); break
    if not dev: return False
    mx = re.search(r"ABS_MT_POSITION_X.*?max (\d+)", ev); my = re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", ev)
    # device coordinates may differ from pixels; scale by the screen size
    sz = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size").stdout.decode())
    W, H = int(sz.group(1)), int(sz.group(2))
    fx = int(mx.group(1)) / W if mx else 1.0; fy = int(my.group(1)) / H if my else 1.0
    def e(t, c, v): return f"sendevent {dev} {t} {c} {v}"
    cmds = []
    steps = 16
    for k in range(steps + 1):
        d = d0 + (d1 - d0) * k / steps
        for slot, sx in ((0, cx - d/2), (1, cx + d/2)):
            cmds.append(e(3, 47, slot))
            if k == 0: cmds.append(e(3, 57, 100 + slot))
            cmds.append(e(3, 58, 60)); cmds.append(e(3, 48, 6))
            cmds.append(e(3, 53, int(sx * fx))); cmds.append(e(3, 54, int(cy * fy)))
        if k == 0: cmds.append(e(1, 330, 1))
        cmds.append(e(0, 0, 0)); cmds.append("sleep 0.25" if k == 0 else "sleep 0.08")
    for slot in (0, 1):
        cmds.append(e(3, 47, slot)); cmds.append(e(3, 57, -1))
    cmds.append(e(1, 330, 0)); cmds.append(e(0, 0, 0))
    cmds.insert(0, "echo start > /sdcard/pinch.log")
    open(f"{out}/{name}-pinch.sh", "w").write("\n".join(cmds))
    adb("push", f"{out}/{name}-pinch.sh", "/sdcard/pinch.sh"); adb("shell", "sh", "/sdcard/pinch.sh")
    time.sleep(1); return True
if os.path.exists("tools/ci/ZOOM_ONLY"):
    # Sheet frames at 1x, a pinch-zoomed frame, a panned frame and a double-tap reset for beam, column, slab and footing.
    pages = [("الكمرات", "z-beam", ["تصميم الكمرة الآن", "تحليل وحساب", "احسب"]),
             ("الأعمدة", "z-col", ["تصميم العمود الآن", "تصميم العمود", "تحليل وحساب", "احسب"]),
             ]
    for label, prefix, calc in pages:
        try:
            restart_app()
            tap_text(["التصميم"], prefix + "-tab", exact=True); scroll_top(3)
            ok = False
            for n in range(1, 8):
                if tap_text([label], prefix + "-find"): ok = True; break
                scroll_top(3); scroll_up(n)
            log.append((prefix + "_open", ok)); time.sleep(2)
            got = False
            for _ in range(5):
                if tap_text(calc, prefix + "-calc"): got = True; break
                scroll_up(2)
            log.append((prefix + "_calc", got)); time.sleep(4)
            box = None
            anchor_y = None
            for k in range(16):
                ns = [(t, bb) for t, bb in nodes(dump(prefix + f"-scan-{k}")) if bb[2] > bb[0] and bb[3] > bb[1] and (t.split("|")[0].strip() in ("DXF", "تفاصيل التسليح", "لوحة تسليح البلاطة", "مسقط التسليح") or "DXF" == t.split("|")[0].strip())]
                ns = [bb for t, bb in ns if 200 < bb[1] < 2100]
                if ns:
                    anchor_y = ns[0][1]
                    if 250 < anchor_y < 600: break
                    d = max(-900, min(900, anchor_y - 400))
                    ya, yb = (1500, 1500 - d) if d > 0 else (800, 800 - d)
                    adb("shell", "input", "swipe", "100", str(ya), "100", str(yb), "400"); time.sleep(1)
                    continue
                adb("shell", "input", "swipe", "100", "1700", "100", "1000", "300"); time.sleep(0.8)
            shot(prefix + "-scan-final")
            if anchor_y is not None:
                box = [42, 400 + 90, 1038, 400 + 90 + 700]
            log.append((prefix + "_canvas", box))
            if box:
                cx, cy = (box[0]+box[2])//2, (box[1]+box[3])//2
                time.sleep(1); shot(prefix + "-fit-1x")
                log.append((prefix + "_pinch", pinch(cx, cy, 150, 600, prefix))); shot(prefix + "-pinched")
                for _z in range(2): tap_text(["+"], prefix + "-plus", exact=True)
                shot(prefix + "-zoomed")
                adb("shell", "input", "swipe", str(cx+300), str(cy+250), str(cx-300), str(cy-250), "400"); time.sleep(1); shot(prefix + "-zoomed-panned")
                tap_text(["1:1"], prefix + "-one", exact=True); time.sleep(1); shot(prefix + "-reset")
        except Exception as e:
            log.append((prefix + "_exception", repr(e)))
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
if os.path.exists("tools/ci/SHEETS_ONLY"):
    # Reinforcement sheets of beam, column and solid slab (default inputs, calculate, open the reinforcement tab, sweep), then the footing page.
    for label, prefix, calc in (("الكمرات", "sh-beam", ["تصميم الكمرة الآن", "تحليل وحساب", "احسب"]),
                                ("الأعمدة", "sh-col", ["تصميم العمود الآن", "تصميم العمود", "تحليل وحساب", "احسب"]),
                                ("المصمتة", "sh-slab", ["تصميم البلاطة", "تصميم البلاطات", "تحليل وحساب", "احسب"])):
        try:
            restart_app()
            tap_text(["التصميم"], prefix + "-tab", exact=True); scroll_top(3)
            ok = False
            for n in range(1, 8):
                if tap_text([label], prefix + "-find"): ok = True; break
                scroll_top(3); scroll_up(n)
            log.append((prefix + "_open", ok)); time.sleep(2); shot(prefix + "-open")
            got = False
            for _ in range(5):
                if tap_text(calc, prefix + "-calc"): got = True; break
                scroll_up(2)
            log.append((prefix + "_calc", got)); time.sleep(4)
            for k in range(6):
                scroll_up(2); shot(prefix + f"-res-{k}"); dump(prefix + f"-res-{k}")
            # Bring the drawing card ("تفاصيل التسليح" or the slab title) into view, then sweep it sideways at the card's own height.
            cy = 1000
            for _try in range(10):
                hit = [b for t, b in nodes(dump(prefix + "-card")) if t.strip() in ("تفاصيل التسليح", "لوحة تسليح البلاطة", "مسقط التسليح")]
                if hit and 250 < hit[0][1] < 1100:
                    cy = hit[0][3] + 500; break
                if hit and hit[0][1] <= 250: scroll_top(1)
                else: scroll_up(1)
            for hk, (xa, xb) in enumerate(((850, 250), (850, 250), (850, 250), (250, 850), (250, 850))):
                adb("shell", "input", "swipe", str(xa), str(min(cy, 1900)), str(xb), str(min(cy, 1900)), "300"); time.sleep(0.8)
                shot(prefix + f"-h{hk}")
            log.append((prefix + "_reinf_tab", tap_text(["تسليح"], prefix + "-reinf", exact=True))); time.sleep(2)
            for k in range(4):
                shot(prefix + f"-reinf-{k}"); dump(prefix + f"-reinf-{k}"); scroll_up(1)
        except Exception as e:
            log.append((prefix + "_exception", repr(e)))
    try:
        footing_block()
    except Exception as e:
        log.append(("footing_exception", repr(e)))
    try:
        combined_block()
    except Exception as e:
        log.append(("combined_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
if os.path.exists("tools/ci/STAIR_ONLY"):
    try:
        stair_block()
        try:
            stair_beam_block()
        except Exception as e:
            log.append(("stair_beam_exception", repr(e)))
        stair_unsupported()
        stair_codes()
        restart_app()
        frame_block()
        restart_app()
        stair_invalid()
        pile_block()
        stale_block("الخزانات", "tank", ["تصميم الخزان الآن"], False, "50.0", "60.0", "0")
        stale_block("حوائط السند", "rw", ["تحليل"], True, "4.0", "5.0")
        stale_block("القواعد الشداد", "strap", ["تحليل وحساب"], False, "1200", "1300")
        stale_block("البلاطات المسطحة", "fs", ["تصميم بلاطة مسطحة"], False, "6.0", "6.5")
    except Exception as e:
        log.append(("stair_exception", repr(e)))
    pull_exported_pdfs()
    open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log)); sys.exit(0)
# 1) blank width
log.append(("clear_width", edit_field("250", "", "d-w0"))); shot("beam-width-blank")
scroll_up(4); shot("beam-after-scroll")
log.append(("calc_blank", press_calc("d-calc1"))); time.sleep(2); shot("beam-blank-calc"); dump("beam-blank-calc")
# 2) fill width and solve
scroll_top()
log.append(("type_width", edit_field("", "250", "d-w1")))
scroll_up(4)
log.append(("calc_solved", press_calc("d-calc2"))); time.sleep(3); shot("beam-solved-1"); scroll_up(3); shot("beam-solved-2"); dump("beam-solved-2")
# 3) edit an input after solving: result must be invalidated
scroll_top(6)
log.append(("edit_after_solve", edit_field("600", "650", "d-w2"))); time.sleep(1)
scroll_up(4); shot("beam-after-edit"); dump("beam-after-edit")
scroll_up(6); shot("beam-after-edit-bottom"); dump("beam-after-edit-bottom")

# 4) steel and seismic screens: capture the first screens and a scrolled sweep
def sweep(prefix, n=5):
    """Capture, scroll, repeat; stop when two screens in a row are identical (bottom reached). n is the cap."""
    prev = None
    for k in range(n):
        shot(f"{prefix}-{k}"); dump(f"{prefix}-{k}")
        cur = open(f"{out}/{prefix}-{k}.png", "rb").read()
        if cur == prev: break
        prev = cur
        scroll_up(2)
def open_from_design(label, prefix):
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    tap_text(["التصميم"], f"{prefix}-tab", exact=True); scroll_top(3)
    ok = False
    for _ in range(4):
        if tap_text([label], f"{prefix}-find"): ok = True; break
        scroll_up(2)
    log.append((prefix + "_open", ok)); time.sleep(2)
    sweep(prefix)
open_from_design("المنشآت المعدنية", "steel")
open_from_design("الزلازل", "seismic")
log.append(("seismic_calc", tap_text(["تحليل القص عند القاعدة"], "seismic-calc-find"))); time.sleep(3)
sweep("seismic-res", 6)
open_from_design("المنشآت المعدنية", "steel2")
log.append(("steel_conn_tab", tap_text(["الوصلات المعدنية"], "steel-conn-find"))); time.sleep(2)
sweep("steelconn", 6)
# 5) steel connection required-input scenarios (bolted shear: clear Vu, then slip-critical, then weld)
scroll_top(6); scroll_up(3)
log.append(("bolt_vu_clear", edit_field("100", "", "steel-vu0"))); shot("steel-bolt-vu-blank")
log.append(("bolt_calc_blank", tap_text(["تصميم الوصلة"], "steel-bolt-calc1"))); time.sleep(2)
scroll_up(4); shot("steel-bolt-calc-blank"); dump("steel-bolt-calc-blank")
def calc_connection(prefix):
    # fill the only empty required field (Vu was cleared), calculate, scroll the result fully into view
    log.append((prefix + "_vu_fill", edit_field("", "100", prefix + "-vu"))); time.sleep(0.5)
    scroll_top(6); scroll_up(3)
    log.append((prefix + "_calc", tap_text(["تصميم الوصلة"], prefix + "-calc"))); time.sleep(2)
    for k in range(3):
        scroll_up(3); shot(f"{prefix}-result-{k}"); dump(f"{prefix}-result-{k}")
scroll_top(6)
log.append(("slip_tab", tap_text(["Slip-Critical"], "steel-slip-find"))); time.sleep(1.5)
shot("steel-slip-0"); dump("steel-slip-0")
scroll_up(2); shot("steel-slip-error-gone"); dump("steel-slip-error-gone")
calc_connection("steel-slip")
scroll_top(6)
log.append(("weld_tab", tap_text(["وصلة لحام"], "steel-weld-find"))); time.sleep(1.5)
shot("steel-weld-0"); dump("steel-weld-0")
calc_connection("steel-weld")

# 6) Hordi slab: ECP default, then Saudi and American selectors, each calculated; then real PDF exports and a reopen check
def pdf_try(prefix):
    for _ in range(6):
        if tap_text(["PDF"], prefix + "-pdf-find"): break
        scroll_up(2)
    time.sleep(5); shot(prefix + "-pdf-after"); dump(prefix + "-pdf-after")
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5); shot(prefix + "-pdf-back")
def calc_hordi(prefix):
    scroll_top(8)
    log.append((prefix + "_cover", fill_hordi_cover()))
    ok = tap_text(["تصميم البلاطة"], prefix + "-calc-find"); log.append((prefix + "_calc", ok)); time.sleep(3)
    sweep(prefix + "-res", 5)
try:
    open_from_design("بلاطة هوردي", "hordi")
    calc_hordi("hordi-ecp")
    pdf_try("hordi-ecp")
    scroll_top(8)
    log.append(("hordi_saudi", tap_text(["Saudi Code", "الكود السعودي"], "hordi-saudi-find"))); time.sleep(1)
    calc_hordi("hordi-sbc")
    scroll_top(8)
    log.append(("hordi_american", tap_text(["American Code", "الكود الأمريكي"], "hordi-aci-find"))); time.sleep(1)
    calc_hordi("hordi-aci")
    adb("shell", "input", "keyevent", "KEYCODE_BACK"); time.sleep(1.5)
    open_from_design("بلاطة هوردي", "hordi-reopen")
except Exception as e:
    log.append(("hordi_exception", repr(e)))
# 7) Pile foundation step
pile_block()
# files the app wrote (debug build: run-as works)
ls = adb("shell", "run-as", pkg, "find", ".", "-name", "*.pdf", "-o", "-name", "*.dxf").stdout.decode("utf8", "ignore")
ls += adb("shell", "find", f"/sdcard/Android/data/{pkg}", "-name", "*.pdf").stdout.decode("utf8", "ignore")
open(f"{out}/pdf-files.txt", "w").write(ls)
for p in [l.strip() for l in ls.splitlines() if l.strip().startswith("./")][:4]:
    d = adb("shell", "run-as", pkg, "cat", p).stdout
    open(f"{out}/exported-" + os.path.basename(p), "wb").write(d)
open(f"{out}/steps.txt", "w").write("\n".join(f"{a}: {b}" for a, b in log))
