package blue.mariner.mariner.tv.di

import android.content.Context
import blue.mariner.mariner.core.design.MarinerImageLoader
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionPersistence
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.core.session.ThemeCachePreferences
import blue.mariner.mariner.tv.account.SessionTvAccountGateway
import blue.mariner.mariner.tv.account.TvAccountGateway
import blue.mariner.mariner.tv.artwork.TvArtworkLoader
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.gateway.SessionTvGateway
import blue.mariner.mariner.tv.gateway.TvGateway
import blue.mariner.mariner.tv.playback.CoroutineTvPlaybackTicker
import blue.mariner.mariner.tv.playback.Media3TvPlaybackEngine
import blue.mariner.mariner.tv.playback.TvPlaybackClientSessionIdProvider
import blue.mariner.mariner.tv.playback.TvPlaybackEngine
import blue.mariner.mariner.tv.playback.TvPlaybackTicker
import blue.mariner.mariner.tv.playback.TvPlaybackTiming
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.session.SessionStoreGateway
import blue.mariner.mariner.tv.theme.SessionTvThemeGateway
import blue.mariner.mariner.tv.theme.TvThemeGateway
import blue.mariner.mariner.tv.theme.TvThemeRepository
import blue.mariner.mariner.tv.theme.TvThemeStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object TvModule {
    @Provides
    @Singleton
    fun provideSessionPersistence(@ApplicationContext context: Context): SessionPersistence =
        SessionStorageFactory.createSessionPersistence(context)

    @Provides
    @Singleton
    fun provideServerAddressPreferences(
        @ApplicationContext context: Context
    ): ServerAddressPreferences = SessionStorageFactory.createServerAddressPreferences(context)

    @Provides
    @Singleton
    fun provideThemeCachePreferences(@ApplicationContext context: Context): ThemeCachePreferences =
        SessionStorageFactory.createThemeCachePreferences(context)

    @Provides
    @Singleton
    fun provideSessionStore(
        persistence: SessionPersistence,
        serverAddressPreferences: ServerAddressPreferences
    ): SessionStore = SessionStore(persistence, serverAddressPreferences)

    @Provides
    @Singleton
    fun provideSessionGateway(sessionStore: SessionStore): SessionGateway =
        SessionStoreGateway(sessionStore)

    @Provides
    @Singleton
    fun provideTvGateway(sessionGateway: SessionGateway): TvGateway =
        SessionTvGateway(sessionGateway)

    @Provides
    @Singleton
    fun provideTvAccountGateway(sessionGateway: SessionGateway): TvAccountGateway =
        SessionTvAccountGateway(sessionGateway)

    @Provides
    @Singleton
    fun provideTvErrorMessages(@ApplicationContext context: Context): TvErrorMessages =
        TvErrorMessages(context)

    @Provides
    @Singleton
    fun provideTvThemeGateway(
        sessionGateway: SessionGateway,
        accountGateway: TvAccountGateway
    ): TvThemeGateway = SessionTvThemeGateway(sessionGateway, accountGateway)

    @Provides
    @Singleton
    fun provideTvThemeStore(
        themeGateway: TvThemeGateway,
        sessionGateway: SessionGateway,
        errorMessages: TvErrorMessages,
        cachePreferences: ThemeCachePreferences
    ): TvThemeStore = TvThemeRepository(
        themeGateway = themeGateway,
        sessionGateway = sessionGateway,
        errorMessages = errorMessages,
        cachePreferences = cachePreferences,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun provideTvArtworkLoader(sessionGateway: SessionGateway): TvArtworkLoader = TvArtworkLoader(
        sessionGateway = sessionGateway,
        loader = MarinerImageLoader.Shared,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun providePlaybackCapabilities(): PlaybackCapabilities = PlaybackCapabilities()

    @Provides
    @Singleton
    fun provideTvPlaybackEngine(@ApplicationContext context: Context): TvPlaybackEngine =
        Media3TvPlaybackEngine(context)

    @Provides
    @Singleton
    fun provideTvPlaybackTicker(): TvPlaybackTicker = CoroutineTvPlaybackTicker()

    @Provides
    @Singleton
    fun provideTvPlaybackTiming(): TvPlaybackTiming = TvPlaybackTiming()

    @Provides
    @Singleton
    fun provideTvPlaybackClientSessionIdProvider(): TvPlaybackClientSessionIdProvider =
        TvPlaybackClientSessionIdProvider { UUID.randomUUID().toString() }
}
