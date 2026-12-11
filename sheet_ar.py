import io, os, re

AR = re.compile(r'[\u0600-\u06FF]')

roots = ['app/src/main/java/com/civileg/app/ui/compose/components/drawings',
         'app/src/main/java/com/civileg/app/shared/reporting',
         'app/src/main/java/com/civileg/app/utils/exporters',
         'app/src/main/java/com/civileg/app/domain/drawing']

total = 0
for root in roots:
    for dp, dn, fn in os.walk(root):
        for f in sorted(fn):
            if not f.endswith('.kt'):
                continue
            p = os.path.join(dp, f)
            n = 0
            for i, l in enumerate(io.open(p, encoding='utf-8').read().split('\n'), 1):
                st = l.strip()
                if st.startswith('//') or st.startswith('*'):
                    continue
                if AR.search(l):
                    n += 1
            if n:
                print(n, p.replace('app/src/main/java/com/civileg/app/', ''))
                total += n
print('total lines with Arabic in the sheet/export layer:', total)
