package blue.mariner.mariner.tv.theme

import blue.mariner.mariner.tv.artwork.TvArtworkLoader
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Hilt entry point used by the TV Application and Activity. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface TvRuntimeEntryPoint {
    fun themeStore(): TvThemeStore

    fun artworkLoader(): TvArtworkLoader
}
