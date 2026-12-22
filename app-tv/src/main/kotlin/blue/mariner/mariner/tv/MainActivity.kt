package blue.mariner.mariner.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import blue.mariner.mariner.core.design.MarinerTheme
import blue.mariner.mariner.tv.theme.TvRuntimeEntryPoint
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val themeStore = EntryPointAccessors.fromApplication(
            applicationContext,
            TvRuntimeEntryPoint::class.java
        ).themeStore()
        themeStore.start()
        lifecycleScope.launch {
            themeStore.awaitReady()
            setContent {
                MarinerTheme {
                    TvRoot()
                }
            }
        }
    }
}
