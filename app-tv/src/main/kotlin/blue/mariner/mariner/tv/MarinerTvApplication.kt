package blue.mariner.mariner.tv

import android.app.Application
import blue.mariner.mariner.tv.theme.TvRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MarinerTvApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        EntryPointAccessors.fromApplication(this, TvRuntimeEntryPoint::class.java).let { entry ->
            entry.artworkLoader().start()
            entry.themeStore().start()
        }
    }
}
