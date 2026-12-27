// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.*

/**
 * IfcWriter — IFC 4×3 (ISO 16739-1:2018) STEP file writer.
 *
 * Creates minimal but valid IFC 4 files for BIM exchange with Revit, Navisworks, Tekla, etc.
 *
 * Supported entities:
 * - IfcProject, IfcSite, IfcBuilding, IfcBuildingStorey
 * - IfcBeam, IfcColumn, IfcSlab, IfcFooting, IfcMember
 * - IfcReinforcingBar, IfcReinforcementDefinition
 * - IfcMaterial, IfcMaterialLayerSet, IfcMaterialLayer
 * - IfcMaterialProfileSet, IfcMaterialProfile
 * - IfcProfileDef (rectangle, circle, I-section, etc.)
 * - IfcExtrudedAreaSolid, IfcShapeRepresentation
 * - IfcOwnerHistory, IfcApplication, IfcUnitAssignment
 *
 * Limitations:
 * - No IfcRelAggregates for spatial hierarchy (simplified)
 * - No IfcRelContainedInSpatialStructure (simplified)
 * - Mesh/exact geometry optional — simplified to extrusions
 * - No IfcRelAssociatesMaterial for materials (simplified)
 *
 * Output: STEP physical file (.ifc) compliant with IFC 4×3 schema.
 *
 * ADR-018: IFC builds on DetailingModel — no re-computation of geometry.
 * ADR-019: IFC4 (ISO 16739) — Revit/Tekla/Navisworks compatible.
 * ADR-020: Pure Kotlin writer — no IfcOpenShell native dependency.
 */
class IfcWriter(private val context: Context) {

    companion object {
        private const val TAG = "IfcWriter"
        private const val IFC_VERSION = "IFC4X3"
        private const val MILLIMETER = 1000.0 // IFC uses millimeters as base unit
    }

    private var entityCounter = 0
    private val entityLines = mutableListOf<String>()
    private val headerLines = mutableListOf<String>()

    /**
     * What the writer refused to put in the file, one line per element, with the reason.
     *
     * The writer states what the design states or it writes nothing: a bar of an assumed diameter and a member of an
     * assumed rectangle are numbers the engine never produced. Whoever wires IFC export reads this and prints it.
     */
    private val refusals = mutableListOf<String>()

    /** The refusals of the last [writeIfc] call, in the order they happened. */
    fun refusals(): List<String> = refusals.toList()

    /**
     * Write a complete IFC file to disk.
     *
     * @param projectName Project name for IfcProject.Name
     * @param elements List of structural elements to export
     * @param outputPath Output file path (must end with .ifc)
     * @return File if successful, null otherwise
     */
    fun writeIfc(
        projectName: String,
        elements: List<IfcElement>,
        outputPath: String
    ): File? {
        // Free-trial limit: one drawing per file written. Refused exports return null.
        if (!com.civileg.app.trial.TrialQuota.tryExport(com.civileg.app.trial.TrialKind.DRAWING)) return null
        val text = buildStepText(projectName, elements)
        val file = File(outputPath)
        file.parentFile?.mkdirs()
        return try {
            FileOutputStream(file).use { out -> out.write(text.toByteArray()) }
            file
        } catch (e: Exception) {
            Log.e(TAG, "IFC write failed: ${e.message}", e)
            null
        }
    }

    /**
     * The STEP text for a project, built without a Context, a file or the trial quota.
     *
     * This is the seam a JVM test parses: the three defects this writer had - an application that referenced itself,
     * an owner history whose OwningUser was an IFCPERSON, and a relationship written under the building's own id -
     * are all visible in the text and none of them need a device to see. A writer that can only be tested through a
     * file on a device is a writer whose STEP ids nobody checks.
     */
    internal fun buildStepText(projectName: String, elements: List<IfcElement>): String {
        entityCounter = 0
        entityLines.clear()
        headerLines.clear()
        refusals.clear()

        initHeader(projectName)

        val projectId = nextId()
        writeProject(projectId, projectName)
        val siteId = nextId()
        writeSite(siteId, projectName)
        val buildingId = nextId()
        writeBuilding(buildingId, projectName, siteId)
        val storeyId = nextId()
        writeBuildingStorey(storeyId, "Ground Floor", buildingId, 0.0)

        elements.forEach { element ->
            writeElement(element, storeyId)
        }

        val sb = StringBuilder()
        headerLines.forEach { sb.append(it).append('\n') }
        sb.append("DATA;\n")
        entityLines.forEach { sb.append(it).append('\n') }
        sb.append("ENDSEC;\n")
        sb.append("END-ISO-10303-21;\n")
        return sb.toString()
    }

    // ══════════════════════════════════════════════════════════════════════
    // HEADER
    // ═════════════════════════════════════════════════════════════════════

    private fun initHeader(projectName: String) {
        val timestamp = Date().toInstant().toString().replace(':', '-')
        headerLines.add("ISO-10303-21;")
        headerLines.add("HEADER;")
        headerLines.add("FILE_DESCRIPTION(('ViewDefinition [CoordinationView]'), '2;1');")
        headerLines.add("FILE_NAME('$projectName.ifc', '$timestamp', ('CivilEG'), ('CivilEG'), 'CivilEG IfcWriter', 'IfcWriter', 'CivilEG');")
        headerLines.add("FILE_SCHEMA(('IFC4X3'));")
        headerLines.add("ENDSEC;")
    }

    // ══════════════════════════════════════════════════════════════════════
    // ID GENERATION
    // ═════════════════════════════════════════════════════════════════════

    private fun nextId(): Int {
        entityCounter++
        return entityCounter
    }

    private fun ref(id: Int): String = "#$id"

    // ═════════════════════════════════════════════════════════════════════
    // HEADER ENTITIES
    // ═════════════════════════════════════════════════════════════════════

    private fun writeProject(id: Int, name: String) {
        val ownerHistoryId = nextId()
        writeOwnerHistory(ownerHistoryId)
        entityLines.add("${ref(id)}=IFCPROJECT('${globalId()}',${ref(ownerHistoryId)},'$name',$,$,$,$,$,$,$);")
    }

    private fun writeOwnerHistory(id: Int) {
        val appId = nextId()
        writeApplication(appId)
        val personId = nextId()
        val orgId = nextId()
        val personAndOrgId = nextId()
        writePersonAndOrganization(personAndOrgId, personId, orgId, "CivilEG", "CivilEG")
        // OwningUser is an IFCPERSONANDORGANIZATION, not an IFCPERSON: passing the person here was a reference to an
        // entity of the wrong type, and the id the person-and-organization was written under was discarded.
        entityLines.add("${ref(id)}=IFCOWNERHISTORY(${ref(appId)},${ref(personAndOrgId)},$,.ADDED.,$,$,$,1728000000);")
    }

    /**
     * The application, and the organization that develops it.
     *
     * IFCAPPLICATION's first argument is the ApplicationDeveloper, an IFCORGANIZATION - not the application's own id,
     * which is what this wrote before: a self-reference that a STEP reader either rejects or resolves to the wrong
     * entity. The organization is written here so the reference has something of the right type to point at.
     */
    private fun writeApplication(id: Int) {
        val version = "1.0"
        val developerId = nextId()
        entityLines.add("${ref(developerId)}=IFCORGANIZATION($,'CivilEG',$,$,$);")
        entityLines.add("${ref(id)}=IFCAPPLICATION(${ref(developerId)},'CivilEG','CivilEG','$version');")
    }

    private fun writePersonAndOrganization(id: Int, personId: Int, orgId: Int, name: String, orgName: String) {
        entityLines.add("${ref(personId)}=IFCPERSON($,'$name',$,$,$,$,$,$);")
        entityLines.add("${ref(orgId)}=IFCORGANIZATION($,'$orgName',$,$,$);")
        entityLines.add("${ref(id)}=IFCPERSONANDORGANIZATION(${ref(personId)},${ref(orgId)},$);")
    }

    // ═════════════════════════════════════════════════════════════════════
    // SPATIAL STRUCTURE
    // ════════════════════════════════════════════════════════════════════

    private fun writeSite(id: Int, name: String) {
        val placementId = nextId()
        writeLocalPlacement(placementId, 0.0, 0.0, 0.0)
        entityLines.add("${ref(id)}=IFCSITE('${globalId()}',$,'$name',$,${ref(placementId)},$,$,.ELEMENT.,$,$,);")
    }

    private fun writeBuilding(id: Int, name: String, siteId: Int) {
        val placementId = nextId()
        writeLocalPlacement(placementId, 0.0, 0.0, 0.0)
        entityLines.add("${ref(id)}=IFCBUILDING('${globalId()}',$,'$name',$,${ref(placementId)},$,$,.ELEMENT.,$,$,);")
        // Relate building to site. The relationship is its own entity: writing it under the building's id gave two
        // entities one STEP id, which is an invalid file, and left the reserved relId unused.
        val relId = nextId()
        entityLines.add("${ref(relId)}=IFCRELAGGREGATES('${globalId()}',$,$,$,${ref(siteId)},(${ref(id)}));")
    }

    private fun writeBuildingStorey(id: Int, name: String, buildingId: Int, elevation: Double) {
        val placementId = nextId()
        writeLocalPlacement(placementId, 0.0, 0.0, elevation * 1000.0) // mm
        entityLines.add("${ref(id)}=IFCBUILDINGSTOREY('${globalId()}',$,'$name',$,${ref(placementId)},$,$,.ELEMENT.,$elevation);")
        // Relate storey to building
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(buildingId)});")
    }

    // ═════════════════════════════════════════════════════════════════════
    // ELEMENT WRITING
    // ════════════════════════════════════════════════════════════════════

    private fun writeElement(element: IfcElement, storeyId: Int) {
        // A model carries what the design states. An element whose shape cannot be written from its own profile is
        // refused here, once, instead of being written from a default: the 12 mm bar and the 300 x 500 rectangle the
        // writer used to substitute were numbers nothing designed.
        if (!statesItsOwnShape(element)) {
            refuse(element, "no usable profile: the element states no dimensions for its shape")
            return
        }
        when (element.entityType) {
            "IfcBeam" -> writeBeam(element, storeyId)
            "IfcColumn" -> writeColumn(element, storeyId)
            "IfcSlab" -> writeSlab(element, storeyId)
            "IfcFooting" -> writeFooting(element, storeyId)
            "IfcMember" -> writeMember(element, storeyId)
            "IfcReinforcingBar" -> writeReinforcingBar(element, storeyId)
            else -> Log.w(TAG, "Unsupported IFC element type: ${element.entityType}")
        }
    }

    /** True when the element's profile states the dimensions the entity it is written as needs. */
    private fun statesItsOwnShape(element: IfcElement): Boolean {
        val profile = element.geometry.extrusionProfile
        return when (element.entityType) {
            "IfcReinforcingBar" -> IfcProfiles.barDiameterMm(profile?.dimensions) != null
            "IfcBeam", "IfcColumn", "IfcMember" ->
                IfcProfiles.statesDimensions(profile?.dimensions, requiredDimensions(profile?.profileType))
            // A slab and a footing are written from their placement and shape representation, not from a profile.
            else -> true
        }
    }

    /** How many dimensions a profile of [type] states, so a profile that states fewer can be refused. */
    private fun requiredDimensions(type: IfcProfileType?): Int = when (type) {
        IfcProfileType.RECTANGLE -> 2
        IfcProfileType.CIRCLE -> 1
        IfcProfileType.I_SECTION -> 4
        IfcProfileType.T_SECTION -> 4
        IfcProfileType.L_SECTION -> 3
        IfcProfileType.PIPE -> 2
        null -> 1
    }

    private fun refuse(element: IfcElement, reason: String) {
        refusals += "${element.entityType} '${element.name}': $reason"
        Log.w(TAG, "IFC element refused: ${element.entityType} '${element.name}': $reason")
    }

    private fun writeBeam(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val representationId = nextId()
        val profileId = nextId()
        val materialId = nextId()
        val shapeRepId = nextId()

        // Write material
        writeMaterial(materialId, element.name)

        // Write profile
        writeProfileDef(profileId, element.geometry.extrusionProfile)

        // Write representation
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','SweptSolid',(${ref(profileId)}));")

        // Write placement
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)

        // Write beam entity
        entityLines.add("${ref(id)}=IFCBEAM('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")

        // Relate to storey
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(storeyId)});")
    }

    private fun writeColumn(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val profileId = nextId()
        val materialId = nextId()
        val shapeRepId = nextId()

        writeMaterial(materialId, element.name)
        writeProfileDef(profileId, element.geometry.extrusionProfile)
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','SweptSolid',(${ref(profileId)}));")
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)
        entityLines.add("${ref(id)}=IFCCOLUMN('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(storeyId)});")
    }

    private fun writeSlab(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val materialId = nextId()
        val shapeRepId = nextId()

        writeMaterial(materialId, element.name)
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','Clipping',(${ref(nextId())}));")
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)
        entityLines.add("${ref(id)}=IFCSLAB('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(storeyId)});")
    }

    private fun writeFooting(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val materialId = nextId()
        val shapeRepId = nextId()

        writeMaterial(materialId, element.name)
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','SweptSolid',(${ref(nextId())}));")
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)
        entityLines.add("${ref(id)}=IFCFOOTING('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(storeyId)});")
    }

    private fun writeMember(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val profileId = nextId()
        val materialId = nextId()
        val shapeRepId = nextId()

        writeMaterial(materialId, element.name)
        writeProfileDef(profileId, element.geometry.extrusionProfile)
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','SweptSolid',(${ref(profileId)}));")
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)
        entityLines.add("${ref(id)}=IFCMEMBER('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")
        entityLines.add("${ref(nextId())}=IFCRELCONTAINEDINSPATIALSTRUCTURE('${globalId()}',$,$,$,(${ref(id)}),${ref(storeyId)});")
    }

    private fun writeReinforcingBar(element: IfcElement, storeyId: Int) {
        val id = nextId()
        val placementId = nextId()
        val representationId = nextId()
        val materialId = nextId()
        val profileId = nextId()

        writeMaterial(materialId, "Reinforcing Steel")
        // statesItsOwnShape has already refused a bar with no diameter, so this is the design's own number. IFC's
        // circle profile takes a radius: passing the diameter through wrote a bar twice the size the design made.
        val barDiameter = IfcProfiles.barDiameterMm(element.geometry.extrusionProfile?.dimensions)!!
        writeProfileDef(profileId, IfcProfile(IfcProfileType.CIRCLE, doubleArrayOf(IfcProfiles.circleRadiusMm(barDiameter))))
        val shapeRepId = nextId()
        entityLines.add("${ref(shapeRepId)}=IFCSHAPEREPRESENTATION(${ref(nextId())},'Body','SweptSolid',(${ref(profileId)}));")
        writeLocalPlacement(placementId, element.placementMatrix[12] * MILLIMETER, element.placementMatrix[13] * MILLIMETER, element.placementMatrix[14] * MILLIMETER)
        entityLines.add("${ref(id)}=IFCREINFORCINGBAR('${globalId()}',$,'${element.name}',$,${ref(placementId)},${ref(shapeRepId)},$,.ELEMENT.);")
    }

    // ═════════════════════════════════════════════════════════════════════
    // SUPPORTING ENTITIES
    // ════════════════════════════════════════════════════════════════════

    private fun writeMaterial(id: Int, name: String) {
        entityLines.add("${ref(id)}=IFCMATERIAL('${globalId()}',$,'$name',$,$);")
    }

    /**
     * The profile definition line for the profile an element states, or false when it states none.
     *
     * It used to substitute a 300 x 500 rectangle for every member, column and beam without a profile, which is a size
     * nothing designed. A caller that reaches here with no profile writes no line, and writeElement has already
     * refused the element, so this false is a safety net rather than the refusal itself.
     */
    private fun writeProfileDef(id: Int, profile: IfcProfile?): Boolean {
        val p = profile ?: return false
        when (p.profileType) {
            IfcProfileType.RECTANGLE -> {
                val b = p.dimensions[0]
                val h = p.dimensions[1]
                entityLines.add("${ref(id)}=IFCRECTANGLEPROFILEDEF('${globalId()}',$,.AREA.,$,$b,$h);")
            }
            IfcProfileType.CIRCLE -> {
                val r = p.dimensions[0]
                entityLines.add("${ref(id)}=IFCCIRCLEPROFILEDEF('${globalId()}',$,.AREA.,$,$r);")
            }
            IfcProfileType.I_SECTION -> {
                val h = p.dimensions[0]
                val b = p.dimensions[1]
                val tw = p.dimensions[2]
                val tf = p.dimensions[3]
                entityLines.add("${ref(id)}=IFCISHAPEPROFILEDEF('${globalId()}',$,.AREA.,$,$h,$b,$tw,$tf,$,$,$,$);")
            }
            else -> {
                entityLines.add("${ref(id)}=IFCARBITRARYCLOSED_PROFILEDEF('${globalId()}',$,.AREA.,$,${ref(nextId())});")
            }
        }
        return true
    }

    private fun writeLocalPlacement(id: Int, x: Double, y: Double, z: Double) {
        val pointId = nextId()
        entityLines.add("${ref(id)}=IFCLOCALPLACEMENT($,${ref(pointId)});")
        entityLines.add("${ref(pointId)}=IFCCARTESIANPOINT(($x,$y,$z));")
    }

    // ══════════════════════════════════════════════════════════════════════
    // HELPERS
    // ═════════════════════════════════════════════════════════════════════

    private fun globalId(): String {
        // IFC GlobalId: compressed UUID (base64-like, 22 chars)
        val uuid = UUID.randomUUID()
        val msb = uuid.mostSignificantBits
        val lsb = uuid.leastSignificantBits
        val bytes = ByteArray(16)
        for (i in 0..7) bytes[i] = (msb.ushr(8 * (7 - i))).toByte()
        for (i in 0..7) bytes[i + 8] = (lsb.ushr(8 * (7 - i))).toByte()
        return base64EncodeGlobalId(bytes)
    }

    private fun base64EncodeGlobalId(bytes: ByteArray): String {
        // IFC GlobalId uses a modified base64 alphabet
        val alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz_$"
        val sb = StringBuilder(22)
        var bitBuffer = 0
        var bitCount = 0
        bytes.forEach { b ->
            bitBuffer = (bitBuffer shl 8) or (b.toInt() and 0xFF)
            bitCount += 8
            while (bitCount >= 6) {
                bitCount -= 6
                sb.append(alphabet[(bitBuffer ushr bitCount) and 0x3F])
            }
        }
        if (bitCount > 0) {
            sb.append(alphabet[(bitBuffer shl (6 - bitCount)) and 0x3F])
        }
        // Pad to 22 chars
        while (sb.length < 22) sb.append('$')
        return sb.toString()
    }
}