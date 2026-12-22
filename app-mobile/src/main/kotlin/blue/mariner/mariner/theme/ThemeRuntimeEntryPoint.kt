package blue.mariner.mariner.theme

import blue.mariner.mariner.artwork.SessionArtworkLoader
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Hilt entry point used by the Application, Activity and root shell. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ThemeRuntimeEntryPoint {
    fun themeStore(): ThemeStore

    fun artworkLoader(): SessionArtworkLoader
}
