package blue.mariner.mariner

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.language.AppLocaleRuntime
import blue.mariner.mariner.language.LocaleRuntimeEntryPoint
import blue.mariner.mariner.theme.ThemeRuntimeEntryPoint
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleRuntime.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val localeController = EntryPointAccessors.fromApplication(
            applicationContext,
            LocaleRuntimeEntryPoint::class.java
        ).appLocaleController()
        val themeStore = EntryPointAccessors.fromApplication(
            applicationContext,
            ThemeRuntimeEntryPoint::class.java
        ).themeStore()
        localeController.start()
        themeStore.start()
        lifecycleScope.launch {
            localeController.awaitReady()
            themeStore.awaitReady()
            if (localeController.activityNeedsRecreate(this@MainActivity)) {
                recreate()
                return@launch
            }
            localeController.attachActivity(this@MainActivity)
            setContent {
                MarinerTheme {
                    MarinerRoot()
                }
            }
        }
    }
}
