// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.civileg.app.R

internal class NoteRule(val regex: Regex, val resId: Int)

internal val noteRules: List<NoteRule> = listOf(
    // Keyed on the words and the two numbers, never on the clause: the clause inside a note is exactly what the
    // citation audits keep correcting, and a rule that hardcodes one goes dead the day that happens, silently, with the
    // page then showing English inside an Arabic screen. The tail "e_min=... → using e_min for design" belongs to this
    // note alone; the other note that carries an eccentricity, the P-M check line, has no e_min in it and cannot match.
    NoteRule(Regex("""Actual e=([\d.]+)mm < e_min=([\d.]+)mm → using e_min for design$"""), R.string.note_col_use_emin),
    // The engine's sentence for this subject is now "Minimum reinforcement governs" (ECPColumn.kt:170); the old
    // "Section capacity exceeds demand" line is not printed anywhere. Same subject, new words.
    NoteRule(Regex("""^Minimum reinforcement governs$"""), R.string.note_col_section_exceeds),
    NoteRule(Regex("""^Cover: ([\d.]+)mm minimum$"""), R.string.note_cover_min),
    NoteRule(Regex("""^Strain-compatibility P-M check at e=([\d.]+)mm: within the diagram$"""), R.string.note_col_pm_within),
    NoteRule(Regex("""^Strain-compatibility P-M check at e=([\d.]+)mm: outside the diagram$"""), R.string.note_col_pm_outside),
    NoteRule(Regex("""^Limitation: the moment capacity is a strain-compatibility screening check.*$""", RegexOption.DOT_MATCHES_ALL), R.string.note_col_pm_limitation_placed),
    NoteRule(Regex("""^Limitation: the moment capacity is a simplified strain-compatibility check.*$""", RegexOption.DOT_MATCHES_ALL), R.string.note_col_pm_limitation),
    // The engine ends this note with its own citation, "per ECP 203-2025 Table 6-7" (ECPColumn.kt:308), and the rule
    // demanded "§4-2-3". Same failure as the e_min rule above: the citation belongs to the emitter, so the pattern
    // stops at the words that do not change and lets whatever citation the engine writes pass through.
    // ECP prints no shear title. SBC writes "SBC 304: Column Shear Design" (SBCColumn.kt:202) and ACI writes
    // "ACI 318 §22.5: Column Shear Design" (ACIColumn.kt:667), so the code name is carried through as a capture
    // instead of being hardcoded to one code.
    NoteRule(Regex("""^(.+): Column Shear Design$"""), R.string.note_col_shear_title),
    // ECP prints no Vc line. SBC and ACI print the same expression, so the note itself now says whose it is
    // ("SBC 304: Vc = ...", "ACI 318: Vc = ...") and the rule carries that name through instead of the resource
    // inventing one. Two engines, one formula, and a reader who can tell which code they are looking at.
    // The Vc line now carries the axial factor when one was supplied: "SBC 304: Vc = 0.17 x 0.524 x √f'c x b x d = 30.4
    // kN". The factor is matched as a non-capturing group so the code name and the number keep their capture positions,
    // and it is optional so the line written without one - and the older shape with the middle dots - still match. A rule
    // keyed to a fixed string is what let an edition year in a note decide whether a line reached its Arabic string.
    // Two rules, because the two lines carry different numbers of values: the no-axial line has the code name and the
    // capacity, the axial one has the code name, the factor and the capacity. One rule with an optional group would
    // hand a two-value string three arguments, which is the shape that crashes at the format call rather than at the
    // match.
    NoteRule(Regex("""^(.+): Vc = 0\.17√f'c·b·d = ([\d.]+) kN$"""), R.string.note_col_vc),
    NoteRule(
        Regex("""^(.+): Vc = 0\.17 x ([\d.]+) x √f'c x b x d = ([\d.]+) kN$"""),
        R.string.note_col_vc_axial
    ),
    NoteRule(
        Regex("""^(.+): no axial force supplied, so Vc is the no-axial value$"""),
        R.string.note_col_vc_no_axial
    ),
    // SBC 304 and ACI 318 write "> φVc" (SBCColumn.kt:207, ACIColumn.kt:673); the rule asked for "> Vc", so neither
    // engine's line ever reached its Arabic string. The φ is optional so an ECP line written without it still matches,
    // and the rest of the sentence stays exact, which is what keeps this from becoming a catch-all.
    NoteRule(Regex("""^Vu \(([\d.]+) kN\) > (?:φ)?Vc → Stirrups required$"""), R.string.note_col_stirrups_required),
    NoteRule(Regex("""^Asv/s = ([\d.]+) mm²/mm$"""), R.string.note_col_asv_s),
    NoteRule(Regex("""^(\d+)mm ties @ (\d+)mm c/c$"""), R.string.note_col_ties),
    NoteRule(Regex("""^Vu \(([\d.]+) kN\) ≤ (?:φ)?Vc → Concrete alone sufficient$"""), R.string.note_col_concrete_alone),
    NoteRule(Regex("""^Minimum reinforcement applied$"""), R.string.note_min_reinf_applied),
    // The column engines name the position the ceiling belongs to ("of an interior column", "of a corner column"),
    // because the ceiling is not the same number on every position. The qualifier is part of the sentence, so the
    // rule accepts it; the localized line carries the two numbers and the position's own row carries the wording.
    NoteRule(Regex("""^Provided steel ([\d.]+) mm2 exceeds the ([\d.]+)% limit(?: of an? (?:interior|edge|corner) column)?: increase the section$"""), R.string.note_reinf_exceeds_max),
    NoteRule(Regex("""^ECP 203 4-2-1-3 \(c\), Eq 4-12-a \(valid for e <= max\(0\.05t, 20 mm\)\)$"""), R.string.note_col_axial_ref),
    // The letters are the ones the printed clause gives: أ for the minimum longitudinal steel and ب for the maximum
    // by position. The engine writes them now, so a rule still matching (a) and (b) matches nothing and the note falls
    // back to its English text - which is how the note-rule guard reported these two as dead. Master's three rules
    // below, from the printed-letters work; the two-layer rule after them is this branch's.
    NoteRule(Regex("""^ECP 203 Sec\. 6-4-7 \(أ\): .*$"""), R.string.note_col_rho_min_ref),
    NoteRule(Regex("""^ECP 203 Sec\. 6-4-7 \(ب\): .*$"""), R.string.note_col_rho_max_ref),
    // Same letters as the two above: the crossties are و and the tie spacing and diameter are ز and ح on the
    // printed clause, so the engine cites those and the rule follows it.
    NoteRule(Regex("""^ECP 203 Sec\. 6-4-7 \(ز، ح\): .*$"""), R.string.note_col_ties_ref),
    // The retaining wall's two-layer note, SBC 304 and ACI 318 11.7.2.3. The code name is carried as a capture because
    // the two engines write the same sentence with their own name in front of it; the clause and the exception are what
    // the note is about, so the pattern stops at the words that do not change.
    NoteRule(Regex("""^(.+) 11\.7\.2\.3: two layers of distributed reinforcement.*$"""), R.string.note_rw_two_layer)
)

/**
 * Display text for a note or warning generated by a calculation engine.
 *
 * The engines write English notes. A note that matches a known pattern is shown from
 * the string resources (ar and en), with the numbers carried over; any other note is
 * shown unchanged, so nothing is hidden when a new note is added.
 */
@Composable
fun localizedEngineNote(note: String): String {
    for (rule in noteRules) {
        val m = rule.regex.find(note) ?: continue
        val args = m.groupValues.drop(1).toTypedArray()
        return if (args.isEmpty()) stringResource(rule.resId) else stringResource(rule.resId, *args)
    }
    return note
}
