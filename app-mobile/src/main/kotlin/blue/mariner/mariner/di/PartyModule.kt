package blue.mariner.mariner.di

import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.party.CoroutinePartySleeper
import blue.mariner.mariner.party.PartyClock
import blue.mariner.mariner.party.PartyDiscovery
import blue.mariner.mariner.party.PartyDiscoveryStore
import blue.mariner.mariner.party.PartyGateway
import blue.mariner.mariner.party.PartyLeaveDispatcher
import blue.mariner.mariner.party.PartySleeper
import blue.mariner.mariner.party.PartyTiming
import blue.mariner.mariner.party.SessionPartyGateway
import blue.mariner.mariner.party.SystemPartyClock
import blue.mariner.mariner.playback.PlaybackGateway
import blue.mariner.mariner.realtime.ViewerInvalidationBus
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

@Module
@InstallIn(SingletonComponent::class)
object PartyModule {
    @Provides
    @Singleton
    fun providePartyGateway(
        sessionGateway: SessionGateway,
        playbackGateway: PlaybackGateway
    ): PartyGateway = SessionPartyGateway(sessionGateway, playbackGateway)

    @Provides
    @Singleton
    fun providePartyLeaveDispatcher(
        partyGateway: PartyGateway,
        sessionGateway: SessionGateway
    ): PartyLeaveDispatcher = PartyLeaveDispatcher(
        partyGateway = partyGateway,
        sessionGateway = sessionGateway,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun providePartyTiming(): PartyTiming = PartyTiming()

    @Provides
    @Singleton
    fun providePartySleeper(): PartySleeper = CoroutinePartySleeper()

    @Provides
    @Singleton
    fun providePartyClock(): PartyClock = SystemPartyClock()

    @Provides
    @Singleton
    fun provideViewerInvalidationBus(): ViewerInvalidationBus = ViewerInvalidationBus()

    @Provides
    @Singleton
    fun providePartyDiscoveryStore(
        sessionGateway: SessionGateway,
        partyGateway: PartyGateway,
        errorMessages: MarinerErrorMessages,
        invalidations: ViewerInvalidationBus,
        sleeper: PartySleeper,
        timing: PartyTiming
    ): PartyDiscoveryStore = PartyDiscoveryStore(
        sessionGateway = sessionGateway,
        partyGateway = partyGateway,
        errorMessages = errorMessages,
        invalidations = invalidations,
        sleeper = sleeper,
        timing = timing,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    )

    @Provides
    @Singleton
    fun providePartyDiscovery(store: PartyDiscoveryStore): PartyDiscovery = store
}
