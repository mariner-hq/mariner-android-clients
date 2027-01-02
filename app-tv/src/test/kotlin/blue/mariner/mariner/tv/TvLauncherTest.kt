package blue.mariner.mariner.tv

import android.content.Context
import android.content.res.Configuration
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.design.R as DesignR
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "xhdpi")
class TvLauncherTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun launcherIconMeetsTvMinimumAtXhdpi() {
        val icon = requireNotNull(app.getDrawable(app.applicationInfo.icon))
        assertEquals(icon.intrinsicWidth, icon.intrinsicHeight)
        assertTrue("Icon width: ${icon.intrinsicWidth}px", icon.intrinsicWidth >= 160)
        icon.toBitmap().writeTvPreview(tvPreviewDirectory("tv-launcher").resolve("icon.png"))
    }

    @Test
    fun bannerShowsPortLightAndSevenLetterNameInEveryLocale() {
        val teal = app.getColor(DesignR.color.mariner_port_light)
        val glow = app.getColor(DesignR.color.mariner_port_light_glow)
        for (language in listOf("en", "ar", "de", "es", "fr", "pt")) {
            val config = Configuration(app.resources.configuration)
            config.setLocale(Locale.forLanguageTag(language))
            val context = app.createConfigurationContext(config)
            assertEquals("Mariner", context.getString(app.applicationInfo.labelRes))
            val banner = requireNotNull(context.getDrawable(app.applicationInfo.banner)).toBitmap()
            assertEquals(320, banner.width)
            assertEquals(180, banner.height)
            banner.writeTvPreview(tvPreviewDirectory("tv-launcher").resolve("$language.png"))

            fun hasInk(x: Int, color: Int) = (55..125).any { y -> banner.getPixel(x, y) == color }
            assertTrue((20..105).count { hasInk(it, teal) } > 40)
            val letters = (106..310).count { hasInk(it, glow) && !hasInk(it - 1, glow) }
            assertEquals(language, 7, letters)
        }
    }
}
