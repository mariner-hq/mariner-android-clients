package blue.mariner.mariner.di

import android.content.Context
import blue.mariner.mariner.core.playback.PlaybackCapabilities
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import blue.mariner.mariner.playback.AndroidTrickplayImageLoader
import blue.mariner.mariner.playback.CoroutinePlaybackTicker
import blue.mariner.mariner.playback.Media3PlaybackEngine
import blue.mariner.mariner.playback.PlaybackClientSessionIdProvider
import blue.mariner.mariner.playback.PlaybackCountdownSleeper
import blue.mariner.mariner.playback.PlaybackEngine
import blue.mariner.mariner.playback.PlaybackGateway
import blue.mariner.mariner.playback.PlaybackTicker
import blue.mariner.mariner.playback.PlaybackTiming
import blue.mariner.mariner.playback.SessionPlaybackGateway
import blue.mariner.mariner.playback.TrickplayImageLoader
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.delay

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {
    @Provides
    @Singleton
    fun providePlaybackGateway(
        sessionGateway: SessionGateway,
        offlineDownloadsGateway: OfflineDownloadsGateway,
        invalidations: ViewerInvalidationBus
    ): PlaybackGateway =
        SessionPlaybackGateway(sessionGateway, offlineDownloadsGateway, invalidations)

    @Provides
    fun providePlaybackCapabilities(): PlaybackCapabilities = PlaybackCapabilities()

    @Provides
    fun providePlaybackEngine(@ApplicationContext context: Context): PlaybackEngine =
        Media3PlaybackEngine(context)

    @Provides
    fun providePlaybackTicker(): PlaybackTicker = CoroutinePlaybackTicker()

    @Provides
    fun providePlaybackClientSessionIdProvider(): PlaybackClientSessionIdProvider =
        PlaybackClientSessionIdProvider { UUID.randomUUID().toString() }

    @Provides
    fun providePlaybackTiming(): PlaybackTiming = PlaybackTiming()

    @Provides
    fun providePlaybackCountdownSleeper(): PlaybackCountdownSleeper =
        PlaybackCountdownSleeper { delay(it) }

    @Provides
    fun provideTrickplayImageLoader(): TrickplayImageLoader = AndroidTrickplayImageLoader()
}
