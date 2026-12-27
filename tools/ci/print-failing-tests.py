#!/usr/bin/env python3
# Copyright (c) 2026 Ahmed Magdy. All rights reserved.
# Proprietary and confidential. No copying, modification, distribution,
# or use in training any AI model without written permission.

"""Print every failing unit test, with the first line of its failure, into the job log.

The test-report artifact needs a token to download, so a lane reading only the job log could not name
the test that failed. Run 49086905025 was red for a day on two tests and nobody could say which. This
reads the JUnit XML the test tasks leave behind - :app's and :core:calculations' - and prints the class,
the test, the first line of the failure (the assertion or exception the run stopped on) and the first
frame inside the app's own code.

Always exits 0: this step reports, it never decides whether the build passes.
"""
import glob
import sys
import xml.etree.ElementTree as ET

# Every module that runs unit tests, not :app alone. :core:calculations holds the engine tests and
# writes its own results tree; a glob on app/build alone reported "(0 failing of N)" while a library
# test was red, which is the same silence this script exists to break.
RESULT_ROOTS = ('app/build/test-results', 'core/calculations/build/test-results')
paths = sorted(p for root in RESULT_ROOTS for p in glob.glob(f'{root}/**/TEST-*.xml', recursive=True))
if not paths:
    print(f'(no JUnit XML under {" or ".join(RESULT_ROOTS)}: the test tasks wrote no results)')
    sys.exit(0)

total = 0
failing = 0
for path in paths:
    try:
        tree = ET.parse(path)
    except ET.ParseError as exc:
        print(f'{path}: cannot parse: {exc}')
        continue
    for case in tree.iter('testcase'):
        total += 1
        bad = case.find('failure')
        if bad is None:
            bad = case.find('error')
        if bad is None:
            continue
        failing += 1
        cls = case.get('classname') or '(no class)'
        name = case.get('name') or '(no name)'
        print(f'FAILED {cls}.{name}')
        first = (bad.get('message') or '').strip().splitlines()
        body = (bad.text or '').strip().splitlines()
        if first:
            print(f'  first line: {first[0][:500]}')
        elif body:
            print(f'  first line: {body[0][:500]}')
        for line in body:
            line = line.strip()
            if line.startswith('at com.civileg'):
                print(f'  {line}')
                break
print(f'({failing} failing of {total} tests)')
