package blue.mariner.mariner

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.LocaleRuntimeEntryPoint
import blue.mariner.mariner.language.MarinerLocaleResources
import blue.mariner.mariner.offline.OfflineRuntimeEntryPoint
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import java.util.Locale

@HiltAndroidApp
class MarinerApplication :
    Application(),
    MarinerLocaleResources {
    private var localizedResourcesContext: Context? = null

    override fun onCreate() {
        super.onCreate()
        EntryPointAccessors.fromApplication(this, OfflineRuntimeEntryPoint::class.java)
            .offlineRuntimeInstaller()
            .install()
        EntryPointAccessors.fromApplication(this, LocaleRuntimeEntryPoint::class.java)
            .appLocaleController()
            .start()
        EntryPointAccessors.fromApplication(this, ThemeRuntimeEntryPoint::class.java)
            .let { entry ->
                entry.artworkLoader().start()
                entry.themeStore().start()
            }
    }

    override fun getResources(): Resources =
        localizedResourcesContext?.resources ?: super.getResources()

    override fun applyLocaleResources(javaLocale: Locale) {
        val configuration = Configuration(super.getResources().configuration)
        AppLocaleRuntime.applyLocale(configuration, javaLocale)
        localizedResourcesContext = createConfigurationContext(configuration)
    }
}
