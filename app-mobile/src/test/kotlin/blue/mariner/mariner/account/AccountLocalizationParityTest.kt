package blue.mariner.mariner.account

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLocalizationParityTest {
    @Test
    fun `theme appearance and avatar strings exist in all six locales without em dashes`() {
        val root = repositoryRoot()
        val catalogText = File(root, "localization/catalog.json").readText()
        assertFalse(catalogText.contains('\u2014'))
        val catalog = Json.parseToJsonElement(catalogText).jsonObject
        val locales = catalog.getValue("locales").jsonArray
        assertTrue(locales.size == 6)
        for (locale in locales) {
            val code = locale.jsonObject.getValue("code").jsonPrimitive.content
            val account = locale.jsonObject.getValue("values").jsonObject
                .getValue("account").jsonObject
            for (key in requireKeys) {
                val value = account[key]?.jsonPrimitive?.content
                assertTrue("$code.account.$key missing or blank", !value.isNullOrBlank())
            }
        }
    }

    @Test
    fun `new mobile strings are generated for every locale and leave tv untouched`() {
        val root = repositoryRoot()
        val mobile = File(root, "app-mobile/src/main/res")
        val tv = File(root, "app-tv/src/main/res")
        val directories =
            listOf("values", "values-ar", "values-de", "values-es", "values-fr", "values-pt")
        for (directory in directories) {
            val mobileXml = File(mobile, "$directory/strings.xml").readText()
            for (name in requireKeys.map { "account_$it" }) {
                assertTrue("$directory missing $name", mobileXml.contains("name=\"$name\""))
            }
            val tvXml = File(tv, "$directory/strings.xml").readText()
            for (name in requireKeys.map { "account_$it" }) {
                assertFalse("$directory tv unexpectedly contains $name", tvXml.contains(name))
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
        val requireKeys = listOf(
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
            "avatarChangeDescription"
        )
    }
}
