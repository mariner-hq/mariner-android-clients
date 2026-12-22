package blue.mariner.mariner.di

import blue.mariner.mariner.account.AccountGateway
import blue.mariner.mariner.account.SessionAccountGateway
import blue.mariner.mariner.session.SessionGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AccountModule {
    @Provides
    @Singleton
    fun provideAccountGateway(sessionGateway: SessionGateway): AccountGateway =
        SessionAccountGateway(sessionGateway)
}
