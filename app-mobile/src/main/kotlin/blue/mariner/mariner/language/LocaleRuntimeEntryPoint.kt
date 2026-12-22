package blue.mariner.mariner.language

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Hilt entry point used by the Application and Activity before injection. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface LocaleRuntimeEntryPoint {
    fun appLocaleController(): AppLocaleController
}
