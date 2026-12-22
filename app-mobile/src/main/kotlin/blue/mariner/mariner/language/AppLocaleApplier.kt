package blue.mariner.mariner.language

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import java.lang.ref.WeakReference
import java.util.Locale

/**
 * Processes a resolved interface locale. Production updates Locale defaults,
 * the application resources wrapper and at most one attached Activity, then
 * recreates that Activity once so Compose resources, RTL direction and API
 * Accept-Language all follow the effective locale.
 */
interface AppLocaleApplier {
    fun apply(locale: AppLocale, recreateActivity: Boolean)

    fun attachActivity(activity: Activity)

    /** Whether the attached Activity was created before the current locale. */
    fun activityNeedsRecreate(activity: Activity): Boolean
}

/** Static runtime override read by Activity.attachBaseContext before content inflates. */
object AppLocaleRuntime {
    @Volatile
    var effectiveLocale: AppLocale? = null

    fun wrap(base: Context): Context {
        val locale = effectiveLocale ?: return base
        val configuration = Configuration(base.resources.configuration)
        applyLocale(configuration, locale.javaLocale)
        return base.createConfigurationContext(configuration)
    }

    fun applyLocale(configuration: Configuration, javaLocale: Locale) {
        configuration.setLocale(javaLocale)
        configuration.setLayoutDirection(javaLocale)
    }
}

/** Application contract for a localized resources context without deprecated APIs. */
interface MarinerLocaleResources {
    fun applyLocaleResources(javaLocale: Locale)
}

/**
 * Production applier. Initial locale application updates only Locale defaults,
 * the application resources wrapper and the static runtime override; an
 * attached Activity is recreated at most once per change. The replacement
 * Activity wraps its base context from [AppLocaleRuntime] before inflating.
 */
class AndroidAppLocaleApplier(private val context: Context) : AppLocaleApplier {
    private var activityRef: WeakReference<Activity>? = null
    private var recreationRequested = false
    private var appliedLocale: AppLocale? = null

    override fun apply(locale: AppLocale, recreateActivity: Boolean) {
        val javaLocale = locale.javaLocale
        Locale.setDefault(javaLocale)
        LocaleList.setDefault(LocaleList(javaLocale))
        AppLocaleRuntime.effectiveLocale = locale
        (context.applicationContext as? MarinerLocaleResources)
            ?.applyLocaleResources(javaLocale)
        val changed = appliedLocale != locale
        appliedLocale = locale
        val activity = activityRef?.get()
        if (activity != null &&
            recreateActivity &&
            changed &&
            !recreationRequested &&
            activityNeedsRecreate(activity)
        ) {
            recreationRequested = true
            activity.recreate()
        }
    }

    override fun attachActivity(activity: Activity) {
        recreationRequested = false
        activityRef = WeakReference(activity)
        appliedLocale = AppLocaleRuntime.effectiveLocale
    }

    override fun activityNeedsRecreate(activity: Activity): Boolean {
        val locale = AppLocaleRuntime.effectiveLocale ?: return false
        val current = activity.resources.configuration.locales
            .takeIf { it.size() > 0 }
            ?.get(0)
            ?.language
            ?.lowercase(Locale.ROOT)
        return current != locale.code
    }
}
