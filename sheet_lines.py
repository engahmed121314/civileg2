import io, re

AR = re.compile(r'[\u0600-\u06FF]')
files = ['app/src/main/java/com/civileg/app/ui/compose/components/drawings/DrawingSummaryFactory.kt',
         'app/src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalSlabDrawing.kt',
         'app/src/main/java/com/civileg/app/ui/compose/components/drawings/ProfessionalWallOpeningDrawing.kt']
for p in files:
    print('=====', p.split('/')[-1])
    for i, l in enumerate(io.open(p, encoding='utf-8').read().split('\n'), 1):
        st = l.strip()
        if AR.search(l) and not (st.startswith('//') or st.startswith('*')):
            print(i, st[:200])
