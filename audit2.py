import io, os, re

p = 'app/src/main/java/com/civileg/app/utils/exporters/ProfessionalEnglishPdfReporter.kt'
L = io.open(p, encoding='utf-8').read().split('\n')
FUN = re.compile(r'^\s*(?:internal |private |public )*fun\s+([A-Za-z0-9_]+)\s*\(')
PARAM = re.compile(r'\b(inputWarnings|designWarnings)\s*:\s*List<String>\??')
sigs = []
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
        sigs.append((m.group(1), i + 1, PARAM.search(sig).group(1)))
print('reporter entry points taking notes:', len(sigs))
for name, ln, param in sigs:
    print('  %-34s %-16s line %d' % (name, param, ln))

names = sorted({s[0] for s in sigs}, key=len, reverse=True)
call = re.compile(r'\b(' + '|'.join(re.escape(n) for n in names) + r')\s*\(')
print()
for dp, _, fs in os.walk('app/src/main/java'):
    for f in sorted(fs):
        if not f.endswith('.kt'):
            continue
        path = os.path.join(dp, f)
        if path == p:
            continue
        LL = io.open(path, encoding='utf-8').read().split('\n')
        for i, l in enumerate(LL, 1):
            m = call.search(l)
            if not m:
                continue
            window = '\n'.join(LL[i - 1:min(i + 40, len(LL))])
            w = re.search(r'\b(inputWarnings|designWarnings)\s*=\s*([^,\n]+)', window)
            print('  %-34s %5d %-28s %s' % (f, i, m.group(1), (w.group(2).strip() if w else '(no note argument)')[:70]))
