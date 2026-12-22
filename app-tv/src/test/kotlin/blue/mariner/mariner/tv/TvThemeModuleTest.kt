package blue.mariner.mariner.tv

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.session.DataStoreThemeCachePreferences
import blue.mariner.mariner.core.session.InMemoryThemeCachePreferences
import blue.mariner.mariner.tv.artwork.TvArtworkLoader
import blue.mariner.mariner.tv.di.TvModule
import blue.mariner.mariner.tv.theme.SessionTvThemeGateway
import blue.mariner.mariner.tv.theme.TvThemeRepository
import blue.mariner.mariner.tv.theme.TvThemeStore
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvThemeModuleTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `module wires theme cache store gateway and artwork loader`() {
        val cache = TvModule.provideThemeCachePreferences(context)
        assertTrue(cache is DataStoreThemeCachePreferences)
        val sessionGateway = FakeTvSessionGateway()
        val accountGateway = TvModule.provideTvAccountGateway(sessionGateway)
        val themeGateway = TvModule.provideTvThemeGateway(sessionGateway, accountGateway)
        assertTrue(themeGateway is SessionTvThemeGateway)
        val store: TvThemeStore = TvModule.provideTvThemeStore(
            themeGateway = themeGateway,
            sessionGateway = sessionGateway,
            errorMessages = TvModule.provideTvErrorMessages(context),
            cachePreferences = InMemoryThemeCachePreferences()
        )
        assertTrue(store is TvThemeRepository)
        val loader: TvArtworkLoader = TvModule.provideTvArtworkLoader(sessionGateway)
        assertNotNull(loader)
    }
}
