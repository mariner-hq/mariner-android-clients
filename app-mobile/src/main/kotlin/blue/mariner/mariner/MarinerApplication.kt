package blue.mariner.mariner

import android.app.Application
import blue.mariner.mariner.offline.OfflineRuntimeEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class MarinerApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        EntryPointAccessors.fromApplication(this, OfflineRuntimeEntryPoint::class.java)
            .offlineRuntimeInstaller()
            .install()
    }
}
