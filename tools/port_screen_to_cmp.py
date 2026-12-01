#!/usr/bin/env python3
"""Mechanical Android Compose screen -> CMP commonMain port (import/resource rewrites only).
Usage: python3 tools/port_screen_to_cmp.py SRC.kt DEST.kt [target_package]
Rewrites: package, app design-system imports -> com.civileg.shared.design.*, R.string/R.drawable -> Res.*,
stringResource/painterResource -> org.jetbrains.compose.resources, LocalConfiguration orientation -> rememberWindowSize().isLandscape,
engine imports from com.civileg.app.utils.* -> com.civileg.shared.tools.* (TEMPORARY until engine module is shared).
Anything else (hiltViewModel, observeAsState, java.*, android.*) is left in place so the compiler lists it: that is the TODO list."""
import re, sys
src, dst = sys.argv[1], sys.argv[2]
pkg = sys.argv[3] if len(sys.argv) > 3 else "com.civileg.shared.tools"
s = open(src, encoding="utf-8").read()
s = re.sub(r"^package .*$", f"package {pkg}", s, count=1, flags=re.M)
for l in ["import androidx.compose.ui.platform.LocalConfiguration", "import android.content.res.Configuration",
          "import com.civileg.app.ui.theme.onColorFor", "import com.civileg.app.R", "import java.util.Locale",
          "import androidx.compose.ui.res.stringResource", "import androidx.compose.ui.res.painterResource"]:
    s = s.replace(l + "\n", "")
s = re.sub(r"import com\.civileg\.app\.ui\.(responsive|components|theme)\.", r"import com.civileg.shared.design.\1.", s)
s = re.sub(r"import com\.civileg\.app\.utils\.tools\.", "import com.civileg.shared.tools.", s)
s = re.sub(r"import com\.civileg\.app\.utils\.", "import com.civileg.shared.tools.", s)
s = s.replace("import com.civileg.shared.design.theme.onColorFor\n", "")
s = s.replace("import com.civileg.shared.design.components.AppText\n",
              "import com.civileg.shared.design.components.AppText\nimport com.civileg.shared.design.responsive.rememberWindowSize\nimport com.civileg.shared.design.theme.onColorFor\nimport civileg_shared_ui.generated.resources.*\nimport org.jetbrains.compose.resources.stringResource\nimport org.jetbrains.compose.resources.painterResource\n", 1)
s = re.sub(r"R\.(string|drawable)\.(\w+)", r"Res.\1.\2", s)
s = re.sub(r"val (title|subtitle|label|desc)Res: Int", r"val \1Res: org.jetbrains.compose.resources.StringResource", s)
s = s.replace("LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE", "rememberWindowSize().isLandscape")
open(dst, "w", encoding="utf-8").write(s)
