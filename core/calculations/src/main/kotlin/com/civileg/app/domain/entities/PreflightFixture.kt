package com.civileg.app.domain.entities

import kotlinx.parcelize.Parcelize

/** Deliberately wrong: a pre-flight fixture that must be reverted before this branch merges. */
@Parcelize
data class PreflightFixture(val value: Int)
