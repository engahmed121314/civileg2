#!/usr/bin/env python3
"""no_prefilled_topping_default must catch a prefilled value and pass an empty one, whatever the spacing.

Run: python3 tools/guards/test_no_prefilled_topping_default_case.py
"""
import importlib.util
import sys
from pathlib import Path

spec = importlib.util.spec_from_file_location(
    "g", Path(__file__).with_name("no_prefilled_topping_default.py")
)
g = importlib.util.module_from_spec(spec)
spec.loader.exec_module(g)

MUST_CATCH = {
    "hordi page, the original defect": '    var toppingThickness by remember { mutableStateOf("50") }\n',
    "waffle page, same defect": '    var toppingThickness by remember { mutableStateOf("50") }\n',
    "slab page field": '    var hordiTopping by remember { mutableStateOf("75") }\n',
    "odd spacing still caught": 'var toppingThickness  by  remember {  mutableStateOf( "50" ) }\n',
    "decimal": '    var hordiTopping by remember { mutableStateOf("0.05") }\n',
}

MUST_PASS = {
    "empty": '    var toppingThickness by remember { mutableStateOf("") }\n',
    "empty with spaces in the literal is still empty text": '    var toppingThickness by remember { mutableStateOf("  ") }\n',
    "a different field": '    var ribWidth by remember { mutableStateOf("150") }\n',
}

failed = False
for name, text in MUST_CATCH.items():
    if not g.check_text(text):
        print(f"FAILED to catch: {name}")
        failed = True
for name, text in MUST_PASS.items():
    if g.check_text(text):
        print(f"FAILED to pass: {name} -> {g.check_text(text)}")
        failed = True

if failed:
    sys.exit(1)
print(f"Topping field guard case test: OK - {len(MUST_CATCH)} caught, {len(MUST_PASS)} passed")
