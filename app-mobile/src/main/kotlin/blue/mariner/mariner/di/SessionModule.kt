package blue.mariner.mariner.di

import android.content.Context
import blue.mariner.mariner.core.session.AppLanguagePreferences
import blue.mariner.mariner.core.session.ServerAddressPreferences
import blue.mariner.mariner.core.session.SessionPersistence
import blue.mariner.mariner.core.session.SessionStorageFactory
import blue.mariner.mariner.core.session.SessionStore
import blue.mariner.mariner.session.SessionGateway
import blue.mariner.mariner.session.SessionStoreGateway
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object SessionModule {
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
    fun provideAppLanguagePreferences(
        @ApplicationContext context: Context
    ): AppLanguagePreferences = SessionStorageFactory.createAppLanguagePreferences(context)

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
}
