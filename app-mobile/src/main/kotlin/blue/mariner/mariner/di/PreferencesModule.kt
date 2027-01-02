package blue.mariner.mariner.di

import android.content.Context
import android.content.res.Resources
import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.core.session.AppLanguagePreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.language.AndroidAppLocaleApplier
import blue.mariner.mariner.language.AppLocaleApplier
import blue.mariner.mariner.language.AppLocaleController
import blue.mariner.mariner.language.SessionLocaleBootProvider
import blue.mariner.mariner.preferences.PlaybackPreferencesSource
import blue.mariner.mariner.preferences.PlaybackProfileCache
import blue.mariner.mariner.preferences.PreferencesRepository
import blue.mariner.mariner.preferences.PreferencesStore
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {
    @Provides
    @Singleton
    fun providePreferencesRepository(
        @ApplicationContext context: Context,
        accountGateway: AccountGateway,
        sessionGateway: SessionGateway,
        errorMessages: MarinerErrorMessages,
        invalidations: ViewerInvalidationBus
    ): PreferencesRepository = PreferencesRepository(
        accountGateway = accountGateway,
        sessionGateway = sessionGateway,
        errorMessages = errorMessages,
        invalidations = invalidations,
        cache = PlaybackProfileCache(context),
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun providePreferencesStore(repository: PreferencesRepository): PreferencesStore = repository

    @Provides
    @Singleton
    fun providePlaybackPreferencesSource(
        repository: PreferencesRepository
    ): PlaybackPreferencesSource = repository

    @Provides
    @Singleton
    fun provideAppLocaleApplier(@ApplicationContext context: Context): AppLocaleApplier =
        AndroidAppLocaleApplier(context)

    @Provides
    @Singleton
    fun provideAppLocaleController(
        appLanguagePreferences: AppLanguagePreferences,
        preferencesStore: PreferencesStore,
        sessionGateway: SessionGateway,
        serverAddressPreferences: ServerAddressPreferences,
        applier: AppLocaleApplier
    ): AppLocaleController {
        val bootProvider = SessionLocaleBootProvider(sessionGateway, serverAddressPreferences)
        return AppLocaleController(
            appLanguagePreferences = appLanguagePreferences,
            preferencesStore = preferencesStore,
            sessionGateway = sessionGateway,
            applier = applier,
            deviceLocaleProvider = {
                val locales = Resources.getSystem().configuration.locales
                if (locales.size() > 0) locales[0] else Locale.ENGLISH
            },
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            localeBootProvider = bootProvider::fetch
        )
    }
}
