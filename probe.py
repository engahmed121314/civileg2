import io, os, re

roots = ['app/src/main/java']
AR = re.compile('[\u0600-\u06FF]')
rows = []
for root in roots:
    for dp, _, fs in os.walk(root):
        for f in sorted(fs):
            if not f.endswith('.kt'):
                continue
            p = os.path.join(dp, f)
            L = io.open(p, encoding='utf-8').read().split('\n')
            for i, l in enumerate(L, 1):
                if re.search(r'\bwarnings\s*=\s*[^,)]', l) and 'warningsEn' not in l:
                    rows.append((p, i, l.strip()[:120]))
print(len(rows), 'call sites pass a warnings list by name')
for p, i, l in rows:
    print('  %-46s %5d  %s' % (p.split('/')[-1], i, l))
