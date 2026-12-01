package com.civileg.app.domain.entities

import com.civileg.core.time.Clock

/**
 * Domain-level project model.
 * NOTE: The Room @Entity version of Project lives in com.civileg.app.db.entities (entities.kt).
 * This class serves as the domain-layer representation, mapped to/from the Room entity
 * by ProjectRepositoryImpl.
 */
data class DomainProject(
    val id: Int = 0,
    val name: String,
    val date: Long = Clock.currentTimeMillis(),
    val designCode: DesignCode,
    val elementType: ElementType,
    val inputs: Map<String, Double>,
    val results: Map<String, Any?>,
    val notes: String = ""
)
