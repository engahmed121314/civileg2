import os, re

root = '.'
roots = ['app/src/main/java', 'core']
pairs = [('warnings', 'warningsEn'), ('codeNotes', 'codeNotesEn')]

files = []
for r in roots:
    for dp, _, fs in os.walk(r):
        for f in fs:
            if f.endswith('.kt'):
                p = os.path.join(dp, f)
                if 'warningsEn' in open(p, encoding='utf-8').read():
                    files.append(p)
files.sort()

def spans(text):
    lines = text.split('\n')
    starts = []
    for i, line in enumerate(lines):
        indent = len(line) - len(line.lstrip(' '))
        t = line.strip()
        if indent <= 8 and (t.startswith('fun ') or t.startswith('private fun ') or
                            t.startswith('internal fun ') or t.startswith('public fun ') or
                            t.startswith('suspend fun ') or ' fun ' in t):
            starts.append(i)
    if not starts:
        return [text]
    out = []
    for n, s in enumerate(starts):
        e = starts[n + 1] if n + 1 < len(starts) else len(lines)
        out.append('\n'.join(lines[s:e]))
    return out

broken = []
for p in files:
    text = open(p, encoding='utf-8').read()
    for sp in spans(text):
        for a, b in pairs:
            na, nb = sp.count(a + '.add('), sp.count(b + '.add(')
            if nb > 0 and na != nb:
                broken.append('%s: %s %d / %s %d' % (p, a, na, b, nb))

print('files with twins:', len(files))
print('mismatches:', len(broken))
for b in broken:
    print('  ', b)
