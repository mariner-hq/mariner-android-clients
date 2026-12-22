package blue.mariner.mariner.di

import android.content.Context
import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.artwork.SessionArtworkLoader
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.session.ThemeCachePreferences
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.theme.SessionThemeGateway
import blue.mariner.mariner.theme.ThemeGateway
import blue.mariner.mariner.theme.ThemeRepository
import blue.mariner.mariner.theme.ThemeStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object ThemeModule {
    @Provides
    @Singleton
    fun provideThemeCachePreferences(@ApplicationContext context: Context): ThemeCachePreferences =
        SessionStorageFactory.createThemeCachePreferences(context)

    @Provides
    @Singleton
    fun provideThemeGateway(
        sessionGateway: SessionGateway,
        accountGateway: AccountGateway
    ): ThemeGateway = SessionThemeGateway(sessionGateway, accountGateway)

    @Provides
    @Singleton
    fun provideThemeStore(
        themeGateway: ThemeGateway,
        sessionGateway: SessionGateway,
        errorMessages: MarinerErrorMessages,
        cachePreferences: ThemeCachePreferences
    ): ThemeStore = ThemeRepository(
        themeGateway = themeGateway,
        sessionGateway = sessionGateway,
        errorMessages = errorMessages,
        cachePreferences = cachePreferences,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun provideSessionArtworkLoader(sessionGateway: SessionGateway): SessionArtworkLoader =
        SessionArtworkLoader(
            sessionGateway = sessionGateway,
            loader = MarinerImageLoader.Shared,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        )
}
