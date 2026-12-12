import io, os, re

PAPER_DIRS = ['app/src/main/java/com/civileg/app/utils', 'app/src/main/java/com/civileg/app/shared/reporting']
FUN = re.compile(r'^\s*(?:internal |private |public |suspend )*fun\s+([A-Za-z0-9_]+)\s*\(')
PARAM = re.compile(r'\b(warnings|inputWarnings|designWarnings|engineWarnings)\s*:\s*List<String>')

sinks = {}
for d in PAPER_DIRS:
    for dp, _, fs in os.walk(d):
        for f in sorted(fs):
            if not f.endswith('.kt'):
                continue
            p = os.path.join(dp, f)
            L = io.open(p, encoding='utf-8').read().split('\n')
            for i, l in enumerate(L):
                m = FUN.match(l)
                if not m:
                    continue
                block = []
                j = i
                while j < len(L) and len(block) < 40:
                    block.append(L[j])
                    if ')' in L[j]:
                        break
                    j += 1
                sig = '\n'.join(block)
                if PARAM.search(sig):
                    sinks[m.group(1)] = (p, i + 1, PARAM.search(sig).group(1))

print('paper functions that take a note list: %d' % len(sinks))
for name, (p, ln, param) in sorted(sinks.items()):
    print('  %-40s %-16s %s:%d' % (name, param, p.split('/')[-1], ln))

# call sites: any line naming one of these functions, then look for the note argument in the next lines
names = sorted(sinks, key=len, reverse=True)
call = re.compile(r'\b(' + '|'.join(re.escape(n) for n in names) + r')\s*\(')
rows = []
for dp, _, fs in os.walk('app/src/main/java'):
    for f in sorted(fs):
        if not f.endswith('.kt'):
            continue
        p = os.path.join(dp, f)
        L = io.open(p, encoding='utf-8').read().split('\n')
        for i, l in enumerate(L, 1):
            m = call.search(l)
            if not m:
                continue
            if sinks[m.group(1)][0] == p and sinks[m.group(1)][1] == i:
                continue
            window = '\n'.join(L[i - 1:min(i + 30, len(L))])
            w = re.search(r'\b(warnings|inputWarnings|designWarnings|engineWarnings)\s*=\s*([^,\n]+)', window)
            rows.append((p, i, m.group(1), w.group(1) if w else '-', w.group(2).strip() if w else '(none)'))

print()
print('call sites: %d' % len(rows))
for p, i, name, param, arg in rows:
    print('  %-34s %5d %-26s %-14s %s' % (p.split('/')[-1], i, name, param, arg[:70]))
