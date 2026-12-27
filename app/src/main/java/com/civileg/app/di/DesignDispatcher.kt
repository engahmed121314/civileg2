// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.di

import javax.inject.Qualifier

/** Marks the dispatcher a design calculation runs on, so a test can substitute one it owns. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class DesignDispatcher
