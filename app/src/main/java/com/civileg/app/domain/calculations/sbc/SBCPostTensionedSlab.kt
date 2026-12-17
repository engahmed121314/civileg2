package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon.f
import com.civileg.app.domain.calculations.base.DeflectionNote
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.*
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Post-tensioned slab, SBC 304-CR-2018 (which adopts ACI 318-14 clause for clause; the numbers below are ACI 318-14 numbering).
 * Replaces the fabricated flat plate this kind used to return.
 *
 * Input meaning, now stated on the page: [SlabType.PostTensioned.prestressForce] is the EFFECTIVE prestress force Pe after all losses, in kN per metre of width
 * (the field used to read "Prestress (kN)" with no unit of width). Losses are not computed here: that needs the jacking force, the tendon area and the profile.
 * [SlabType.PostTensioned.eccentricity] is the tendon's distance below the section centroid at midspan, mm.
 *
 * Scope: one simply supported strip per metre across the short span. Continuous or fixed ends need the secondary moments of the actual tendon profile
 * (8.6.2.4, statically indeterminate prestress), which are not implemented, so they are refused rather than approximated.
 *
 * Checks, all from the entered values:
 *  - Geometry: the tendon must fit inside the section (h/2 - cover - 10 mm).
 *  - Average prestress Pe/A >= 0.9 MPa (8.6.2.1, the two-way slab minimum, applied here as a floor with its source named).
 *  - Service at midspan under D+L: bottom fibre tension <= 0.5 sqrt(f'c) (stricter than the Class U limit of 24.5.2.1, so a pass passes either limit);
 *    top fibre compression <= 0.60 f'c (24.5.4.1, total load).
 *  - Service under dead load only: top fibre compression <= 0.45 f'c (24.5.4.1, sustained load).
 *  - Ultimate flexure (20.3.2.3) with the tendon: fps per 20.3.2.3.1 (bonded, gamma_p = 0.55, the conservative value for strand other than low-relaxation)
 *    or 20.3.2.3.2 (unbonded, with the span/dp branches and the fpe + 420 and 0.90 fpu caps), phi from the tendon strain (Table 21.2.2), phi Mn >= Mu.
 *    Without the tendon area and fpu this is NOT ASSESSED and the verdict stays incomplete.
 *  - Bonded reinforcement for unbonded tendons: As = Table 7.6.1.1 minimum (24.4.3.2), designed as ordinary bars.
 *  - Shear: 22.5.6.1 for nonprestressed members with d = max(0.8h, dp); the prestress contribution of 22.5.5.2 is not taken (conservative).
 *  - Balanced load 8 Pe e / l^2 and the elastic camber are reported as information. Deflection acceptance is NOT ASSESSED (24.2 not implemented).
 */
internal object SBCPostTensionedSlab {
    fun design(slab: SlabType.PostTensioned, fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", slab.thickness)
        InputGuard.positive("shortSpan", slab.shortSpan)
        InputGuard.positive("longSpan", slab.longSpan)
        InputGuard.positive("prestressForce", slab.prestressForce)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)
        val edges = listOf(slab.supportConditions.edgeA, slab.supportConditions.edgeB, slab.supportConditions.edgeC, slab.supportConditions.edgeD)
        require(edges.all { it == EdgeCondition.SIMPLY_SUPPORTED }) {
            "Post-tensioned slab: only simply supported edges are implemented; continuous or fixed ends need the secondary moments of the tendon profile (8.6.2.4) / الأطراف المستمرة تحتاج عزوم ثانوية غير مطبقة"
        }
        require(slab.tendonType != TendonType.EXTERNAL) {
            "Post-tensioned slab: external tendons are not implemented (no deviator geometry, no second-order effects) / الشد الخارجي غير مطبق"
        }

        val h = slab.thickness
        val lx = min(slab.shortSpan, slab.longSpan)
        val lMm = lx * 1000.0
        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu
        val wService = dead + live
        val pe = slab.prestressForce                  // kN/m, effective
        val e = slab.eccentricity                     // mm below centroid
        val a = 1000.0 * h                            // mm2 per metre
        val s = 1000.0 * h * h / 6.0                  // mm3 per metre
        val dp = h / 2.0 + e                          // mm from the compression face

        val failures = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        val notes = mutableListOf<String>()
        notes.add("SBC 304-CR-2018 (ACI 318-14 numbering) post-tensioned strip, 1 m wide, short span ${f(lx, 2)} m, simply supported")
        notes.add(ld.text)
        notes.add("Pe = ${f(pe, 0)} kN/m effective after losses (entered, not computed), e = ${f(e, 0)} mm below the centroid, dp = ${f(dp, 1)} mm")

        // 1. Tendon fits in the section
        val eMax = h / 2.0 - cover - 10.0
        if (e > eMax) warn(failures,
            "لا مركزية الوتَر ${f(e, 0)} مم تتجاوز h/2 - الغطاء - 10 = ${f(eMax, 0)} مم: الوتَر لا يتسع داخل المقطع",
            "Tendon eccentricity ${f(e, 0)} mm exceeds h/2 - cover - 10 = ${f(eMax, 0)} mm: the tendon does not fit in the section")
        if (e < 0.0) warn(warnings,
            "لا مركزية سالبة: الوتَر أعلى مركز المقطع، وهذا يعكس الحمل الموازن وإجهادات منتصف البحر",
            "Negative eccentricity: the tendon sits above the centroid, which reverses the balanced load and the midspan stresses")

        // 2. Average prestress, 8.6.2.1
        val fpc = pe * 1000.0 / a
        if (fpc < 0.9) warn(failures,
            "متوسط الإجهاد المسبق ${f(fpc, 3)} MPa أقل من 0.9 MPa (8.6.2.1، والحد الأدنى للاتجاهين مطبق هنا كحد أدنى): زِد Pe أو قلل السمك",
            "Average prestress ${f(fpc, 3)} MPa is below 0.9 MPa (8.6.2.1, the two-way minimum applied here as a floor): increase Pe or reduce the thickness")

        // 3. Service stresses at midspan
        val mTotal = wService * lx * lx / 8.0
        val mDead = dead * lx * lx / 8.0
        val pN = pe * 1000.0
        val sigmaAxial = pN / a
        val sigmaBend = pN * e / s
        val sigmaTotal = mTotal * 1e6 / s
        val sigmaDead = mDead * 1e6 / s
        // Sign convention: [sigmaBend] is the magnitude of P e / S, compressive at the tendon side (the bottom, for positive e).
        val ftBottom = -sigmaAxial - sigmaBend + sigmaTotal      // tension positive at the bottom fibre
        val fcTop = sigmaAxial - sigmaBend + sigmaTotal          // compression positive at the top fibre
        val ftTop = -fcTop
        val fcTopDead = sigmaAxial - sigmaBend + sigmaDead
        val ftAllow = 0.5 * sqrt(fc)
        if (ftBottom > ftAllow) warn(failures,
            "الخدمة: شد الليف السفلي عند منتصف البحر ${f(ftBottom, 2)} MPa يتجاوز ${f(ftAllow, 2)} MPa (0.5 جذر f'c، أشد من حد الفئة U في 24.5.2.1): زِد Pe أو e أو السمك",
            "Service: bottom fibre tension at midspan ${f(ftBottom, 2)} MPa exceeds ${f(ftAllow, 2)} MPa (0.5 sqrt(f'c), stricter than the Class U limit of 24.5.2.1): increase Pe, e or the thickness")
        if (fcTop > 0.60 * fc) warn(failures,
            "الخدمة: ضغط الليف العلوي تحت الحمل الكلي ${f(fcTop, 2)} MPa يتجاوز ${f(0.60 * fc, 2)} MPa (0.60 f'c، 24.5.4.1)",
            "Service: top fibre compression under total load ${f(fcTop, 2)} MPa exceeds ${f(0.60 * fc, 2)} MPa (0.60 f'c, 24.5.4.1)")
        if (fcTopDead > 0.45 * fc) warn(failures,
            "الخدمة: ضغط الليف العلوي تحت الحمل الميت فقط ${f(fcTopDead, 2)} MPa يتجاوز ${f(0.45 * fc, 2)} MPa (0.45 f'c، 24.5.4.1)",
            "Service: top fibre compression under dead load only ${f(fcTopDead, 2)} MPa exceeds ${f(0.45 * fc, 2)} MPa (0.45 f'c, 24.5.4.1)")
        if (ftTop > ftAllow) warn(warnings,
            "شد الألياف العلوية تحت الحمل الميت ${f(ftTop, 2)} MPa يتجاوز ${f(ftAllow, 2)} MPa: حدود الشد 24.5.2.2 عند منطقة الركيزة غير محسوبة",
            "Top fibre tension under dead load ${f(ftTop, 2)} MPa exceeds ${f(ftAllow, 2)} MPa: the 24.5.2.2 tension limits at the support region are not assessed")

        // 4. Ultimate flexure, 20.3.2.3
        val aps = slab.tendonAreaMm2PerM
        val fpu = slab.tendonStrengthMpa
        var asBonded = SbcSolidSlab.asMin(fy, h)
        var phiMn: Double? = null
        val mu = wu * lx * lx / 8.0
        if (aps == null || fpu == null || aps <= 0.0 || fpu <= 0.0) {
            warn(warnings,
                "العزم الأقصى: مساحة الأوتار (mm2/m) و fpu (MPa) غير مُدخلة، فـ fps و Mn و phi Mn (20.3.2.3) غير محسوبة والحكم يبقى غير مكتمل",
                "Ultimate flexure: tendon area (mm2/m) and fpu (MPa) are not entered, so fps, Mn and phi Mn (20.3.2.3) are NOT ASSESSED and the verdict stays incomplete")
        } else {
            val fpe = pN / aps
            if (fpe > 0.80 * fpu) warn(failures,
                "إجهاد الوتَر الفعّال ${f(fpe, 1)} MPa يتجاوز 0.80 fpu = ${f(0.80 * fpu, 1)} MPa: راجع Pe ومساحة الأوتار",
                "Effective tendon stress ${f(fpe, 1)} MPa exceeds 0.80 fpu = ${f(0.80 * fpu, 1)} MPa: check Pe and the tendon area")
            val rhoP = aps / (1000.0 * dp)
            val b1 = SbcSolidSlab.beta1(fc)
            val fps = when (slab.tendonType) {
                TendonType.BONDED -> min(fpu * (1.0 - 0.55 / b1 * rhoP * fpu / fc), 0.90 * fpu)
                else -> {
                    val term = if (lMm / dp <= 35.0) fc / (100.0 * rhoP) else fc / (300.0 * rhoP)
                    min(min(fpe + 70.0 + term, fpe + 420.0), 0.90 * fpu)
                }
            }
            val t = aps * fps
            val aStr = t / (0.85 * fc * 1000.0)
            val c = aStr / b1
            val mn = t * (dp - aStr / 2.0) / 1e6
            val epsT = 0.003 * (dp - c) / c
            val epsY = fy / SBCSlabCommon.ES
            val phi = when {
                epsT >= 0.005 -> 0.90
                epsT <= epsY -> 0.65
                else -> 0.65 + 0.25 * (epsT - epsY) / (0.005 - epsY)
            }
            phiMn = phi * mn
            notes.add("fps = ${f(fps, 1)} MPa (${if (slab.tendonType == TendonType.BONDED) "20.3.2.3.1, gamma_p 0.55" else "20.3.2.3.2, l/dp = ${f(lMm / dp, 1)}"}), rho_p = ${f(rhoP, 5)}, a = ${f(aStr, 1)} mm, eps_t = ${f(epsT, 4)}, Mn = ${f(mn, 1)} kN.m/m, phi = ${f(phi, 3)}, phi Mn = ${f(phi * mn, 1)} kN.m/m vs Mu = ${f(mu, 1)} kN.m/m")
            if (phi * mn < mu) warn(failures,
                "العزم الأقصى: phi Mn ${f(phi * mn, 1)} kN.m/m أقل من Mu ${f(mu, 1)} kN.m/m (20.3.2.3): زِد الأوتار أو الحديد المُلصق أو السمك",
                "Ultimate flexure: phi Mn ${f(phi * mn, 1)} kN.m/m is below Mu ${f(mu, 1)} kN.m/m (20.3.2.3): add tendons, bonded steel or thickness")
            if (slab.tendonType == TendonType.UNBONDED) {
                asBonded = SbcSolidSlab.asMin(fy, h)
                notes.add("Unbonded tendons: bonded reinforcement As = ${f(asBonded, 0)} mm2/m (24.4.3.2 with the Table 7.6.1.1 minimum) at the tension face")
            }
        }
        val asSec = asBonded
        val sec = SBCSlabCommon.distribution(asSec, min(3.0 * h, 450.0))

        // 5. Shear, 22.5.6.1 with d = max(0.8h, dp)
        val dShear = maxOf(0.8 * h, dp)
        val phiVc = SbcSolidSlab.phiVc(fc, dShear)
        val vu = maxOf(wu * lx / 2.0 - wu * dShear / 1000.0, 0.0)
        val shearFail = vu > phiVc
        if (shearFail) warn(failures,
            "القص: Vu ${f(vu)} kN/m على مسافة d من وجه الركيزة يتجاوز phi Vc ${f(phiVc)} kN/m (22.5.6.1، جدول 21.2.1؛ ولا تُحسب مساهمة السبق 22.5.5.2): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m at d from the support face exceeds phi Vc ${f(phiVc)} kN/m (22.5.6.1, Table 21.2.1; the prestress contribution of 22.5.5.2 is not taken): increase the thickness")

        // 6. Balanced load and camber, information only
        val wBal = 8.0 * pe * (e / 1000.0) / (lx * lx)
        val ecMod = 4700.0 * sqrt(fc)
        val ig = 1000.0 * h * h * h / 12.0
        // 1 kN/m2 on a 1 m strip is 1 N/mm: wBal is used directly as N/mm.
        val camber = 5.0 * wBal * Math.pow(lMm, 4.0) / (384.0 * ecMod * ig)
        notes.add("Balanced load 8 Pe e / l^2 = ${f(wBal, 2)} kN/m2 upward; elastic camber ${f(camber, 2)} mm on the uncracked section, Ec = ${f(ecMod, 0)} MPa")
        val ptDefl = DeflectionNote.notImplementedPrestressed(
            code = DesignCode.SBC,
            clause = "SBC 304-CR-18 24.2",
            sentence = "Deflection: SBC 304-CR-18 24.2 is not implemented here; balanced load and camber are information only",
            site = "SBCPostTensionedSlab",
            ar = "الترخيم: البند 24.2 من SBC 304-CR-18 غير منفَّذ هنا؛ الحمل الموازن والتقوس معلومات فقط"
        )
        warn(warnings,
            ptDefl.textAr,
            ptDefl.text)
        SBCSlabCommon.selfWeightWarning(dead, h)?.let { warnings.add(it) }

        val main = SBCSlabCommon.designStrip("Bonded steel at the tension face", "الحديد المُلصق عند وجه الشد", 0.0, fc, fy, h, cover, min(3.0 * h, 450.0))
        val flexure = SBCSlabCommon.flexureResult(
            main, phiVc, vu, h, false, false, failures, warnings, notes, sec, asSec
        )
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = flexure,
            shearCheck = SBCSlabCommon.shearResult(vu, phiVc, dShear, shearFail),
            deflectionCheck = DeflectionCheckResult(
                ratio = 0.0,
                isSafe = true,
                message = "NOT ASSESSED, deflection calculation (24.2) required; balanced load ${f(wBal, 2)} kN/m2, elastic camber ${f(camber, 2)} mm",
                recommendation = "Calculate the deflection per 24.2 with the cracked section and the long-term multiplier"
            ),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = BarLayout(0.0, 0.0, BarDirection.SHORT, 0.0, 0),
                bottomBars = SBCSlabCommon.bars(sec.first, sec.second, BarDirection.SHORT, lMm, 1000.0),
                distributionBars = SBCSlabCommon.bars(sec.first, sec.second, BarDirection.LONG, lMm, 1000.0),
                additionalBars = emptyList()
            ),
            concreteVolume = lx * slab.longSpan * h / 1000.0,
            formworkArea = lx * slab.longSpan,
            inventoryAnalysis = null,
            postTensionCalculations = PostTensionCalculations(
                prestressForce = pe,
                equivalentLoad = wBal,
                camber = camber,
                // This path computes no transfer stress; it used to carry 0.0 here, which a card printing every
                // field would have shown as a result. The field is absent and says so.
                stressAtTransfer = null,
                stressAtService = ftBottom,
                isSafe = failures.isEmpty(),
                notComputed = listOf(
                    PTNotComputed(
                        PTField.STRESS_AT_TRANSFER,
                        "not computed: this path reports the effective force, the balanced load, the camber and the " +
                            "service stress, and computes no transfer stress."
                    )
                )
            ),
            warnings = flexure.warnings,
            warningsEn = flexure.warningsEn,
            codeNotes = notes
        )
    }
}
