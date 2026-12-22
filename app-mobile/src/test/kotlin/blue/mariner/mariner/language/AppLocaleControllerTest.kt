package blue.mariner.mariner.language

import android.app.Activity
import android.content.Context
import android.os.LocaleList
import android.view.View
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.LocaleBootResponse
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackPreferences
import blue.mariner.mariner.core.session.InMemoryAppLanguagePreferences
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import blue.mariner.mariner.discovery.testSession
import blue.mariner.mariner.playback.awaitCondition
import blue.mariner.mariner.preferences.PreferenceRecord
import blue.mariner.mariner.preferences.PreferencesState
import blue.mariner.mariner.preferences.PreferencesStore
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppLocaleControllerTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDownScope() {
        scope.cancel()
    }

    private class FakePreferencesStore : PreferencesStore {
        private val mutable = MutableStateFlow(PreferencesState())
        override val state: StateFlow<PreferencesState> = mutable
        override val playbackPreferences: StateFlow<PlaybackPreferences> =
            MutableStateFlow(PlaybackPreferences())

        override fun onForeground() = Unit
        override fun onBackground() = Unit
        override fun ensureLoaded() = Unit
        override fun refresh() = Unit
        override fun submit(key: String, value: JsonElement) = Unit
        override fun reset(key: String) = Unit

        fun publish(language: String?, loaded: Boolean = true) {
            val preferences = if (language == null) {
                emptyList()
            } else {
                listOf(
                    PreferenceRecord(
                        key = "interface.language",
                        value = JsonPrimitive(language),
                        source = "profile",
                        kind = "language",
                        section = "interface"
                    )
                )
            }
            mutable.value = PreferencesState(
                loaded = loaded,
                loading = false,
                preferences = preferences
            )
        }
    }

    private class FakeApplier : AppLocaleApplier {
        val applied = mutableListOf<Pair<AppLocale, Boolean>>()
        var attached: Activity? = null
        var needsRecreate = false

        override fun apply(locale: AppLocale, recreateActivity: Boolean) {
            applied += locale to recreateActivity
        }

        override fun attachActivity(activity: Activity) {
            attached = activity
        }

        override fun activityNeedsRecreate(activity: Activity): Boolean = needsRecreate
    }

    private fun controller(
        storage: InMemoryAppLanguagePreferences = InMemoryAppLanguagePreferences(),
        session: FakeSessionGateway = FakeSessionGateway(testSession()),
        store: FakePreferencesStore = FakePreferencesStore(),
        applier: FakeApplier = FakeApplier(),
        deviceLocale: Locale = Locale.US,
        localeBootProvider: suspend () -> LocaleBootResponse? = { null }
    ): Triple<AppLocaleController, FakeApplier, FakePreferencesStore> {
        val controller = AppLocaleController(
            appLanguagePreferences = storage,
            preferencesStore = store,
            sessionGateway = session,
            applier = applier,
            deviceLocaleProvider = { deviceLocale },
            scope = scope,
            localeBootProvider = localeBootProvider
        )
        return Triple(controller, applier, store)
    }

    @Test
    fun `applies every shipped locale and reports RTL for Arabic`() = runTest {
        AppLocale.entries.forEach { expected ->
            val storage = InMemoryAppLanguagePreferences(expected.code)
            val (controller, applier, _) = controller(storage = storage)
            controller.start()
            controller.awaitReady()
            val state = controller.state.value
            assertEquals(expected, state.locale)
            assertEquals(AppLocaleSource.Profile, state.source)
            assertTrue(state.ready)
            assertEquals(listOf(expected to false), applier.applied)
            assertEquals(expected == AppLocale.AR, state.locale.isRightToLeft)
        }
    }

    @Test
    fun `reset to device and sign out reset the locale and clear persistence`() = runTest {
        val storage = InMemoryAppLanguagePreferences("fr")
        val session = FakeSessionGateway(testSession())
        val (controller, applier, _) = controller(
            storage = storage,
            session = session,
            deviceLocale = Locale.GERMANY
        )
        controller.start()
        controller.awaitReady()
        assertEquals(AppLocale.FR, controller.state.value.locale)

        session.sessionState.value = null
        val reset = controller.state.awaitState { it.locale == AppLocale.DE }
        assertEquals(AppLocaleSource.Device, reset.source)
        awaitCondition { storage.storedValue == null }
        assertEquals(
            listOf(AppLocale.FR to false, AppLocale.DE to true),
            applier.applied
        )
    }

    @Test
    fun `account switch resets to device then syncs the new profile override`() = runTest {
        val storage = InMemoryAppLanguagePreferences("fr")
        val session = FakeSessionGateway(testSession())
        val (controller, _, store) = controller(storage = storage, session = session)
        controller.start()
        controller.awaitReady()
        assertEquals(AppLocale.FR, controller.state.value.locale)

        session.sessionState.value = testSession(userId = "user-2", username = "other")
        controller.state.awaitState { it.locale == AppLocale.EN }
        awaitCondition { storage.storedValue == null }
        store.publish("es")
        val switched = controller.state.awaitState { it.locale == AppLocale.ES }
        assertEquals(AppLocaleSource.Profile, switched.source)
        awaitCondition { storage.storedValue == "es" }
    }

    @Test
    fun `syncs confirmed preferences without recreating for a no-op locale`() = runTest {
        val storage = InMemoryAppLanguagePreferences("fr")
        val (controller, applier, store) = controller(storage = storage)
        controller.start()
        controller.awaitReady()
        assertEquals(1, applier.applied.size)

        store.publish("fr")
        awaitCondition { controller.state.value.ready }
        assertEquals(1, applier.applied.size)
        assertEquals(AppLocale.FR, controller.state.value.locale)

        store.publish("ar")
        val arabic = controller.state.awaitState { it.locale == AppLocale.AR }
        assertTrue(arabic.locale.isRightToLeft)
        assertEquals(2, applier.applied.size)
        assertEquals(true, applier.applied.last().second)
        awaitCondition { storage.storedValue == "ar" }

        store.publish("")
        val device = controller.state.awaitState { it.locale == AppLocale.EN }
        assertEquals(AppLocaleSource.Device, device.source)
        assertEquals(3, applier.applied.size)
        awaitCondition { storage.storedValue == null }
    }

    @Test
    fun `preferences loaded before device match do not override device locale`() = runTest {
        val store = FakePreferencesStore()
        store.publish("")
        val (controller, applier, _) = controller(store = store, deviceLocale = Locale.FRANCE)
        controller.start()
        controller.awaitReady()
        val state = controller.state.awaitState { it.ready }
        assertEquals(AppLocale.FR, state.locale)
        assertEquals(AppLocaleSource.Device, state.source)
        assertEquals(1, applier.applied.size)
    }

    @Test
    fun `unsupported device and server locales fall back safely`() = runTest {
        val store = FakePreferencesStore()
        store.publish("zh")
        val (controller, _, _) = controller(
            store = store,
            deviceLocale = Locale.Builder().setLanguage("zz").build(),
            localeBootProvider = {
                LocaleBootResponse(
                    serverDefault = "zz",
                    acceptLanguage = "zz",
                    profileLanguage = ""
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val fallback = controller.state.awaitState { it.locale == AppLocale.EN }
        assertEquals(AppLocaleSource.Fallback, fallback.source)
        assertEquals(AppLocale.EN, fallback.locale)
    }

    @Test
    fun `unsupported device uses a non English server default`() = runTest {
        val store = FakePreferencesStore()
        store.publish("")
        val (controller, applier, _) = controller(
            store = store,
            deviceLocale = Locale.Builder().setLanguage("zz").build(),
            localeBootProvider = {
                LocaleBootResponse(
                    serverDefault = "de",
                    acceptLanguage = "zz",
                    profileLanguage = ""
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val serverDefault = controller.state.awaitState { it.locale == AppLocale.DE }
        assertEquals(AppLocaleSource.ServerDefault, serverDefault.source)
        assertEquals(AppLocale.DE, serverDefault.locale)
        assertTrue(applier.applied.any { it.first == AppLocale.DE })
    }

    @Test
    fun `profile override wins over device and server default`() = runTest {
        val store = FakePreferencesStore()
        store.publish("fr")
        val (controller, _, _) = controller(
            store = store,
            deviceLocale = Locale.US,
            localeBootProvider = {
                LocaleBootResponse(
                    serverDefault = "de",
                    acceptLanguage = "de-DE",
                    profileLanguage = "fr"
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val profile = controller.state.awaitState { it.locale == AppLocale.FR }
        assertEquals(AppLocaleSource.Profile, profile.source)
    }

    @Test
    fun `signed out boot default and sign in reloads boot`() = runTest {
        val store = FakePreferencesStore()
        store.publish("")
        val session = FakeSessionGateway(null)
        var bootCalls = 0
        val (controller, applier, _) = controller(
            store = store,
            session = session,
            deviceLocale = Locale.Builder().setLanguage("zz").build(),
            localeBootProvider = {
                bootCalls += 1
                LocaleBootResponse(
                    serverDefault = "de",
                    acceptLanguage = "",
                    profileLanguage = ""
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val device = controller.state.awaitState { it.locale == AppLocale.DE }
        assertEquals(AppLocaleSource.ServerDefault, device.source)
        assertEquals(1, bootCalls)

        session.sessionState.value = testSession()
        controller.state.awaitState { it.ready }
        awaitCondition { bootCalls == 2 }
        assertEquals(AppLocale.DE, controller.state.value.locale)
        assertTrue(applier.applied.map { it.first }.contains(AppLocale.DE))
    }

    @Test
    fun `boot profile language applies before preferences finish loading`() = runTest {
        val store = FakePreferencesStore()
        val (controller, _, _) = controller(
            store = store,
            deviceLocale = Locale.US,
            localeBootProvider = {
                LocaleBootResponse(
                    serverDefault = "de",
                    acceptLanguage = "en-US",
                    profileLanguage = "fr"
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val profile = controller.state.awaitState { it.locale == AppLocale.FR }
        assertEquals(AppLocaleSource.Profile, profile.source)
    }

    @Test
    fun `device locale prefers over server default when supported`() = runTest {
        val store = FakePreferencesStore()
        store.publish("")
        val (controller, _, _) = controller(
            store = store,
            deviceLocale = Locale.FRANCE,
            localeBootProvider = {
                LocaleBootResponse(
                    serverDefault = "de",
                    acceptLanguage = "fr-FR",
                    profileLanguage = ""
                )
            }
        )
        controller.start()
        controller.awaitReady()
        val state = controller.state.awaitState { it.locale == AppLocale.FR }
        assertEquals(AppLocaleSource.Device, state.source)
    }

    @Test
    fun `boot endpoint error falls back to device locale`() = runTest {
        val store = FakePreferencesStore()
        store.publish("")
        val (controller, _, _) = controller(
            store = store,
            deviceLocale = Locale.FRANCE,
            localeBootProvider = { throw MarinerError.Network(IOException("offline")) }
        )
        controller.start()
        controller.awaitReady()
        val state = controller.state.awaitState { it.locale == AppLocale.FR }
        assertEquals(AppLocaleSource.Device, state.source)
        assertEquals(AppLocale.FR, state.locale)
    }

    @Test
    fun `unsupported server locale uses supported device locale`() = runTest {
        val store = FakePreferencesStore()
        store.publish("zh")
        val (controller, _, _) = controller(store = store, deviceLocale = Locale.GERMANY)
        controller.start()
        controller.awaitReady()
        val state = controller.state.awaitState { it.locale == AppLocale.DE }
        assertEquals(AppLocaleSource.Device, state.source)
    }

    @Test
    fun `persisted override localizes relaunch before network and signed out restore clears it`() =
        runTest {
            val storage = InMemoryAppLanguagePreferences()
            storage.store("pt")
            val (relaunch, applier, _) = controller(
                storage = storage,
                session = FakeSessionGateway(null)
            )
            relaunch.start()
            relaunch.awaitReady()
            assertEquals(AppLocale.PT, relaunch.state.value.locale)
            assertEquals(1, applier.applied.size)

            relaunch.onRestoreCompleted(signedIn = false)
            val reset = relaunch.state.awaitState { it.locale == AppLocale.EN }
            assertEquals(AppLocaleSource.Device, reset.source)
            awaitCondition { storage.storedValue == null }

            relaunch.onRestoreCompleted(signedIn = false)
            assertEquals(2, applier.applied.size)
        }

    @Test
    fun `stale write ordering keeps the latest persisted locale`() = runTest {
        val storage = InMemoryAppLanguagePreferences()
        val (controller, _, store) = controller(storage = storage)
        controller.start()
        controller.awaitReady()
        store.publish("fr")
        store.publish("de")
        store.publish("es")
        val final = controller.state.awaitState { it.locale == AppLocale.ES }
        assertEquals(AppLocale.ES, final.locale)
        awaitCondition { storage.storedValue == "es" }
    }

    @Test
    fun `reports whether an attached activity needs recreation`() {
        val activity = Robolectric.buildActivity(Activity::class.java).get()
        val fake = FakeApplier().apply { needsRecreate = true }
        val controller = AppLocaleController(
            appLanguagePreferences = InMemoryAppLanguagePreferences(),
            preferencesStore = FakePreferencesStore(),
            sessionGateway = FakeSessionGateway(testSession()),
            applier = fake,
            deviceLocaleProvider = { Locale.US },
            scope = scope
        )
        controller.attachActivity(activity)
        assertEquals(activity, fake.attached)
        assertTrue(controller.activityNeedsRecreate(activity))
    }

    @Test
    fun `production applier updates default locale application resources and RTL wrapping`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val originalDefault = Locale.getDefault()
        val originalLocales = LocaleList.getDefault()
        val applier = AndroidAppLocaleApplier(context)
        try {
            applier.apply(AppLocale.AR, recreateActivity = false)
            assertEquals("ar", Locale.getDefault().language)
            assertEquals("ar", context.resources.configuration.locales[0].language)
            assertEquals(
                "ar",
                AppLocaleRuntime.wrap(context).resources.configuration.locales[0].language
            )
            assertEquals(
                View.LAYOUT_DIRECTION_RTL,
                AppLocaleRuntime.wrap(context).resources.configuration.layoutDirection
            )
            val mediaRequest = blue.mariner.mariner.core.api.MediaRequestResolver(
                "https://media.example.com"
            ).streamRequest("item-1")
            assertEquals("ar", mediaRequest.header("Accept-Language"))

            applier.apply(AppLocale.DE, recreateActivity = false)
            assertEquals("de", Locale.getDefault().language)
            assertEquals("de", context.resources.configuration.locales[0].language)
            val wrapped = AppLocaleRuntime.wrap(context).resources.configuration
            assertEquals("de", wrapped.locales[0].language)
            assertEquals(View.LAYOUT_DIRECTION_LTR, wrapped.layoutDirection)

            applier.apply(AppLocale.FR, recreateActivity = false)
            assertEquals("fr", context.resources.configuration.locales[0].language)
            assertEquals(
                "Préférences",
                context.getString(R.string.preferences_title)
            )
            applier.apply(AppLocale.ES, recreateActivity = false)
            assertEquals("es", context.resources.configuration.locales[0].language)
            applier.apply(AppLocale.PT, recreateActivity = false)
            assertEquals("pt", context.resources.configuration.locales[0].language)
            applier.apply(AppLocale.EN, recreateActivity = false)
            assertEquals("en", context.resources.configuration.locales[0].language)
            assertFalse(
                AppLocaleRuntime.effectiveLocale?.isRightToLeft == true
            )
        } finally {
            Locale.setDefault(originalDefault)
            LocaleList.setDefault(originalLocales)
            AppLocaleRuntime.effectiveLocale = null
            (context.applicationContext as? MarinerLocaleResources)
                ?.applyLocaleResources(originalDefault)
        }
    }
}
