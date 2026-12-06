import io
p='app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPHordiSlabDesign.kt'
s=io.open(p,encoding='utf-8').read()
def sub(old,new):
    global s
    assert s.count(old)==1,(old[:60],s.count(old))
    s=s.replace(old,new)
sub('''        val cMaxOverD = ECP2025FlexureLimits.cMaxOverD(fy)
        val cMaxText = String.format("%.3f", cMaxOverD)''','''        // Table 4-1 prints rows for fy 240 to 700. Outside that span there is no c/d limit for the grade, and the
        // comparisons below are false for NaN, so an uncovered grade would read as a pass. It is not assessed instead.
        val ductilityCovered = ECP2025FlexureLimits.covers(fy)
        val cMaxOverD = ECP2025FlexureLimits.cMaxOverD(fy)
        val cMaxText = String.format("%.3f", cMaxOverD)
        if (!ductilityCovered) {
            warnH(warnList, "fy ${fy.toInt()} N/mm2 is outside Table 4-1 (${ECP2025FlexureLimits.FY_MIN.toInt()} to ${ECP2025FlexureLimits.FY_MAX.toInt()}): no ductility limit c/d is defined for this grade, so the rib ductility is not assessed")
        }''')
sub('''            if (cOverD > cMaxOverD) {''','''            if (ductilityCovered && cOverD > cMaxOverD) {''')
sub('''            if (cOverDAdopted > cMaxOverD) {''','''            if (ductilityCovered && cOverDAdopted > cMaxOverD) {''')
sub('''        val isSafe = flexureSafe && shearSafe && areaSufficient && bondAssessed && serv.assessed && serv.safe''',
'''        // An uncovered grade has no ductility limit to pass, so it cannot read as safe on that count either.
        val isSafe = flexureSafe && shearSafe && areaSufficient && bondAssessed && serv.assessed && serv.safe && ductilityCovered''')
sub('''            assessedFailure = !(flexureSafe && shearSafe && areaSufficient) || (serv.assessed && !serv.safe),''',
'''            assessedFailure = !(flexureSafe && shearSafe && areaSufficient) || (serv.assessed && !serv.safe) || !ductilityCovered,''')
io.open(p,'w',encoding='utf-8').write(s)
print("ok")
