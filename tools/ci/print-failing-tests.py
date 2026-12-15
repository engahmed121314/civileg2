#!/usr/bin/env python3
"""Print every failing unit test, with the first line of its failure, into the job log.

The test-report artifact needs a token to download, so a lane reading only the job log could not name
the test that failed. Run 49086905025 was red for a day on two tests and nobody could say which. This
reads the JUnit XML the test task leaves behind and prints the class, the test, the first line of the
failure (the assertion or exception the run stopped on) and the first frame inside the app's own code.

Always exits 0: this step reports, it never decides whether the build passes.
"""
import glob
import sys
import xml.etree.ElementTree as ET

paths = sorted(glob.glob('app/build/test-results/**/TEST-*.xml', recursive=True))
if not paths:
    print('(no JUnit XML under app/build/test-results: the test task wrote no results)')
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
