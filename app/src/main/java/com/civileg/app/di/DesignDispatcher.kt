package com.civileg.app.di

import javax.inject.Qualifier

/** Marks the dispatcher a design calculation runs on, so a test can substitute one it owns. */
@Qualifier
@Retention(AnnotationRetention.RUNTIME)
annotation class DesignDispatcher
