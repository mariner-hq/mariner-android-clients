package blue.mariner.mariner.di

import blue.mariner.mariner.core.offline.OfflineDownloadRepository
import blue.mariner.mariner.discovery.DiscoveryBreadthGateway
import blue.mariner.mariner.discovery.DiscoveryGateway
import blue.mariner.mariner.discovery.SessionDiscoveryBreadthGateway
import blue.mariner.mariner.discovery.SessionDiscoveryGateway
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DiscoveryModule {
    @Provides
    @Singleton
    fun provideDiscoveryGateway(
        sessionGateway: SessionGateway,
        downloads: OfflineDownloadRepository
    ): DiscoveryGateway = SessionDiscoveryGateway(sessionGateway, downloads)

    @Provides
    @Singleton
    fun provideDiscoveryBreadthGateway(sessionGateway: SessionGateway): DiscoveryBreadthGateway =
        SessionDiscoveryBreadthGateway(sessionGateway)
}
