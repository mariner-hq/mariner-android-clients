package blue.mariner.mariner.tv

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TvThemeLocalizationTest {
    @Test
    fun `tv theme and avatar strings exist in all six locales and stay out of mobile`() {
        val root = repositoryRoot()
        val catalogText = File(root, "localization/catalog.json").readText()
        assertFalse(catalogText.contains('\u2014'))
        val catalog = JSONObject(catalogText)
        val locales = catalog.getJSONArray("locales")
        assertTrue(locales.length() == 6)
        val directories = listOf(
            "values",
            "values-ar",
            "values-de",
            "values-es",
            "values-fr",
            "values-pt"
        )
        for (index in 0 until locales.length()) {
            val locale = locales.getJSONObject(index)
            val code = locale.getString("code")
            val account = locale.getJSONObject("values").getJSONObject("tvAccount")
            for (key in themeKeys) {
                val value = account.optString(key)
                assertTrue("$code.tvAccount.$key missing or blank", value.isNotBlank())
            }
        }
        for (directory in directories) {
            val tvXml = File(root, "app-tv/src/main/res/$directory/strings.xml").readText()
            val mobileXml = File(root, "app-mobile/src/main/res/$directory/strings.xml").readText()
            for (key in themeKeys) {
                val name = "tvAccount_$key"
                assertTrue("$directory missing $name", tvXml.contains("name=\"$name\""))
                assertFalse(
                    "$directory mobile unexpectedly contains $name",
                    mobileXml.contains(name)
                )
            }
        }
    }

    @Test
    fun `builtin theme copy exists for both shells in all six locales`() {
        val root = repositoryRoot()
        val catalog = JSONObject(File(root, "localization/catalog.json").readText())
        val locales = catalog.getJSONArray("locales")
        val expected = listOf(
            "marinerDarkName",
            "marinerDarkDescription",
            "marinerLightName",
            "marinerLightDescription",
            "kidName",
            "kidDescription",
            "highContrastName",
            "highContrastDescription",
            "turtleName",
            "turtleDescription",
            "midnightCinemaName",
            "midnightCinemaDescription",
            "vaporwaveName",
            "vaporwaveDescription",
            "forestName",
            "forestDescription",
            "paperName",
            "paperDescription"
        )
        for (index in 0 until locales.length()) {
            val locale = locales.getJSONObject(index)
            val code = locale.getString("code")
            val themes = locale.getJSONObject("values").getJSONObject("builtinThemes")
            for (key in expected) {
                assertTrue("$code.builtinThemes.$key blank", themes.getString(key).isNotBlank())
            }
        }
        val directories = listOf(
            "values",
            "values-ar",
            "values-de",
            "values-es",
            "values-fr",
            "values-pt"
        )
        for (directory in directories) {
            for (app in listOf("app-mobile", "app-tv")) {
                val xml = File(root, "$app/src/main/res/$directory/strings.xml").readText()
                for (key in expected) {
                    val name = "builtinThemes_$key"
                    assertTrue("$app $directory missing $name", xml.contains(name))
                }
            }
        }
    }

    private fun repositoryRoot(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "localization/catalog.json")
            if (candidate.isFile) return dir
            dir = dir.parentFile
        }
        error("Could not locate localization/catalog.json")
    }

    private companion object {
        val themeKeys = listOf(
            "appearance",
            "serverDefaultTheme",
            "serverDefaultThemeDescription",
            "themeLoading",
            "themeLoadError",
            "themeSaveError",
            "themeSelected",
            "themeApplying",
            "avatarTitle",
            "avatarHint",
            "avatarUseInitials",
            "avatarPortraitNour",
            "avatarPortraitZaina",
            "avatarOptionFormat",
            "avatarSelected",
            "avatarChange",
            "avatarChangeDescription",
            "avatarDescription",
            "profileInvalid",
            "profileFailed",
            "profileNotStored"
        )
    }
}
