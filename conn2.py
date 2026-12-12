import io, re

P = 'app/src/main/java/com/civileg/app/domain/calculations/ecp/SteelConnectionDesign.kt'
s = io.open(P, encoding='utf-8').read()

# 1. result fields
old = ("    val warnings: List<String>,       // تحذيرات التصميم\n"
       "    val codeNotes: List<String>       // ملاحظات الكود\n"
       ")")
new = ("    val warnings: List<String>,       // تحذيرات التصميم\n"
       "    val codeNotes: List<String>,      // ملاحظات الكود\n"
       "    val warningsEn: List<String> = emptyList(),\n"
       "    val codeNotesEn: List<String> = emptyList()\n"
       ")")
assert s.count(old) == 1, s.count(old)
s = s.replace(old, new)

# 2. list declarations inside designBoltedConnection only
old_decl = ("        val warnings = mutableListOf<String>()\n"
            "        val codeNotes = mutableListOf<String>()\n")
new_decl = ("        val warnings = mutableListOf<String>()\n"
            "        val warningsEn = mutableListOf<String>()\n"
            "        val codeNotes = mutableListOf<String>()\n"
            "        val codeNotesEn = mutableListOf<String>()\n")
n = s.count(old_decl)
print('declaration blocks with this shape:', n)
idx = s.index('fun designBoltedConnection(')
# replace the first block that appears after designBoltedConnection starts
cut = s.index(old_decl, idx)
s = s[:cut] + new_decl + s[cut + len(old_decl):]

# 3. pass at the BoltDesignResult construction
m = re.search(r'return BoltDesignResult\((?:[^()]|\([^()]*\))*?\)', s, re.S)
assert m, 'construction not found'
block = m.group(0)
assert 'warnings = warnings' in block and 'warningsEn' not in block, block[-300:]
new_block = block.replace('warnings = warnings,', 'warnings = warnings,\n            warningsEn = warningsEn,')
if 'warnings = warnings' in new_block and 'warningsEn = warningsEn' not in new_block:
    new_block = new_block.replace('warnings = warnings', 'warnings = warnings,\n            warningsEn = warningsEn')
new_block = new_block.replace('codeNotes = codeNotes', 'codeNotes = codeNotes,\n            codeNotesEn = codeNotesEn')
s = s.replace(block, new_block)

io.open(P, 'w', encoding='utf-8').write(s)
print('fields + declarations + construction wired')
print('braces', s.count('{') - s.count('}'), 'parens', s.count('(') - s.count(')'))
print(new_block[-420:])
