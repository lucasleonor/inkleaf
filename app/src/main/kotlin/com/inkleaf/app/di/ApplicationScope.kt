package com.inkleaf.app.di

import javax.inject.Qualifier

/**
 * Qualifier for the app-wide living [kotlinx.coroutines.CoroutineScope]
 * (see [AppModule.applicationScope]). Distinguishes him from other
 * injectable Scopes and does the Injection self-explanatory.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope
