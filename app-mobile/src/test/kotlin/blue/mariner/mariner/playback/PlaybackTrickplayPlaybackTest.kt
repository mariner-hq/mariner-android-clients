package blue.mariner.mariner.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.core.app.ApplicationProvider
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.playback.PlaybackTrickplayTile
import blue.mariner.mariner.core.testing.MainDispatcherRule
import blue.mariner.mariner.discovery.FakeSessionGateway
import blue.mariner.mariner.discovery.awaitState
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
class PlaybackTrickplayPlaybackTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `manifest loads lazily and scrubbing resolves tile through injected image loader`() =
        runTest {
            val gateway = FakePlaybackGateway()
            val manifest = sampleTrickplayManifest(frameCount = 4, intervalSeconds = 10)
            gateway.trickplayHandler = { manifest }
            val image = testImageBitmap()
            val loader = FakeTrickplayImageLoader(decodeResult = image)
            gateway.spriteFetchHandler = {
                TrickplaySpriteFetchResult.Success(byteArrayOf(1, 2, 3))
            }
            val engine = FakePlaybackEngine()
            val viewModel = createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                trickplayImageLoader = loader
            )

            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            val ready = viewModel.uiState.awaitState {
                it.phase == PlaybackUiPhase.Ready && it.extras.trickplayAvailable
            }
            assertNull(ready.extras.trickplayPreview)
            assertTrue(gateway.spriteFetchRequests.isEmpty())
            assertEquals(listOf("item-1"), gateway.trickplayRequests)

            viewModel.previewTrickplay(25_000L)
            val loading = viewModel.uiState.awaitState {
                it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Loading
            }
            assertEquals(25_000L, loading.extras.trickplayPreview?.timestampMs)
            val preview = viewModel.uiState.awaitState {
                it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Ready
            }
            val readyPreview = preview.extras.trickplayPreview as PlaybackTrickplayPreviewUi.Ready
            assertEquals(25_000L, readyPreview.timestampMs)
            assertEquals(image, readyPreview.image)

            val fetch = gateway.spriteFetchRequests.single()
            assertEquals("item-1", fetch.itemId)
            assertEquals(testPlaybackTiming.trickplayMaxSpriteBytes, fetch.maxBytes)
            assertTrue(
                fetch.request.urlString.endsWith("/api/v1/items/item-1/trickplay/sprite.jpg")
            )
            val decode = loader.decodeCalls.single()
            assertEquals(3, decode.first)
            assertEquals(manifest.resolve(25.0), decode.second)
            assertEquals(2, decode.second.frameIndex)
            assertEquals(PlaybackTrickplayTile(2, 20.0, 0, 1, 0, 90, 160, 90), decode.second)

            viewModel.previewTrickplay(35_000L)
            val cached = viewModel.uiState.awaitState {
                (it.extras.trickplayPreview as? PlaybackTrickplayPreviewUi.Ready)
                    ?.timestampMs == 35_000L
            }
            assertEquals(35_000L, cached.extras.trickplayPreview?.timestampMs)
            assertEquals(1, gateway.spriteFetchRequests.size)
            assertEquals(2, loader.decodeCalls.size)
            assertEquals(3, loader.decodeCalls.last().second.frameIndex)

            viewModel.clearTrickplayPreview()
            assertNull(viewModel.uiState.value.extras.trickplayPreview)
            viewModel.close()
            assertTrue(loader.releaseCount >= 1)
        }

    @Test
    fun `missing invalid or empty manifest hides trickplay without blocking playback`() = runTest {
        val nullGateway = FakePlaybackGateway()
        nullGateway.trickplayHandler = { null }
        val nullEngine = FakePlaybackEngine()
        val nullViewModel = createPlaybackViewModel(
            context = context,
            gateway = nullGateway,
            engine = nullEngine
        )
        nullViewModel.load("item-1", "Missing")
        awaitCondition { nullEngine.prepares.size == 1 }
        nullEngine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { nullGateway.trickplayRequests.size == 1 }
        assertFalse(nullViewModel.uiState.value.extras.trickplayAvailable)
        nullViewModel.previewTrickplay(10_000L)
        withContext(Dispatchers.Default) { delay(20L) }
        assertTrue(nullGateway.spriteFetchRequests.isEmpty())
        assertNull(nullViewModel.uiState.value.extras.trickplayPreview)
        nullViewModel.close()

        val invalidGateway = FakePlaybackGateway()
        invalidGateway.trickplayHandler = { sampleTrickplayManifest(thumbWidth = 0) }
        val invalidEngine = FakePlaybackEngine()
        val invalidViewModel = createPlaybackViewModel(
            context = context,
            gateway = invalidGateway,
            engine = invalidEngine
        )
        invalidViewModel.load("item-1", "Invalid")
        awaitCondition { invalidEngine.prepares.size == 1 }
        invalidEngine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { invalidGateway.trickplayRequests.size == 1 }
        assertFalse(invalidViewModel.uiState.value.extras.trickplayAvailable)
        invalidViewModel.previewTrickplay(10_000L)
        withContext(Dispatchers.Default) { delay(20L) }
        assertTrue(invalidGateway.spriteFetchRequests.isEmpty())
        assertNull(invalidViewModel.uiState.value.extras.trickplayPreview)
        invalidViewModel.close()
    }

    @Test
    fun `sprite 404 shows failed fallback and self heals manifest once`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.trickplayHandler = { sampleTrickplayManifest() }
        gateway.spriteFetchHandler = { TrickplaySpriteFetchResult.Missing }
        val loader = FakeTrickplayImageLoader()
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            trickplayImageLoader = loader
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        viewModel.uiState.awaitState {
            it.phase == PlaybackUiPhase.Ready && it.extras.trickplayAvailable
        }

        viewModel.previewTrickplay(10_000L)
        viewModel.uiState.awaitState {
            it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Failed
        }
        awaitCondition { gateway.trickplayRequests.size == 2 }
        awaitCondition { viewModel.uiState.value.extras.trickplayAvailable }
        assertTrue(loader.decodeCalls.isEmpty())

        viewModel.previewTrickplay(20_000L)
        awaitCondition { gateway.spriteFetchRequests.size == 2 }
        viewModel.uiState.awaitState {
            it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Failed
        }
        withContext(Dispatchers.Default) { delay(30L) }
        assertEquals(2, gateway.trickplayRequests.size)
        assertTrue(loader.decodeCalls.isEmpty())
        viewModel.close()
    }

    @Test
    fun `oversized sprite and failed sprite show fallback without decoding`() = runTest {
        listOf(
            TrickplaySpriteFetchResult.TooLarge,
            TrickplaySpriteFetchResult.Failed
        ).forEach { result ->
            val gateway = FakePlaybackGateway()
            gateway.trickplayHandler = { sampleTrickplayManifest() }
            gateway.spriteFetchHandler = { result }
            val loader = FakeTrickplayImageLoader()
            val engine = FakePlaybackEngine()
            val viewModel = createPlaybackViewModel(
                context = context,
                gateway = gateway,
                engine = engine,
                trickplayImageLoader = loader
            )
            viewModel.load("item-1", "Arrival")
            awaitCondition { engine.prepares.size == 1 }
            engine.emit(PlaybackEngineEvent.Ready)
            awaitCondition { viewModel.uiState.value.extras.trickplayAvailable }
            viewModel.previewTrickplay(10_000L)
            viewModel.uiState.awaitState {
                it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Failed
            }
            assertTrue(loader.decodeCalls.isEmpty())
            assertEquals(1, gateway.trickplayRequests.size)
            viewModel.close()
        }
    }

    @Test
    fun `sprite fetch timeout shows failure fallback`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.trickplayHandler = { sampleTrickplayManifest() }
        gateway.spriteFetchHandler = {
            CompletableDeferred<Unit>().await()
            TrickplaySpriteFetchResult.Failed
        }
        val loader = FakeTrickplayImageLoader()
        val engine = FakePlaybackEngine()
        val timing = testPlaybackTiming.copy(trickplayFetchTimeoutMs = 25L)
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            timing = timing,
            trickplayImageLoader = loader
        )
        viewModel.load("item-1", "Timeout")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { viewModel.uiState.value.extras.trickplayAvailable }
        viewModel.previewTrickplay(10_000L)
        viewModel.uiState.awaitState {
            it.extras.trickplayPreview is PlaybackTrickplayPreviewUi.Failed
        }
        assertTrue(loader.decodeCalls.isEmpty())
        viewModel.close()
    }

    @Test
    fun `new scrub cancels previous preview and ignores stale sprite result`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.trickplayHandler = { sampleTrickplayManifest() }
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<TrickplaySpriteFetchResult>()
        var calls = 0
        gateway.spriteFetchHandler = {
            calls += 1
            if (calls == 1) {
                firstStarted.complete(Unit)
                releaseFirst.await()
            } else {
                TrickplaySpriteFetchResult.Success(byteArrayOf(9, 8, 7))
            }
        }
        val loader = FakeTrickplayImageLoader(decodeResult = testImageBitmap())
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            trickplayImageLoader = loader
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { viewModel.uiState.value.extras.trickplayAvailable }

        viewModel.previewTrickplay(10_000L)
        awaitCondition { firstStarted.isCompleted }
        viewModel.previewTrickplay(50_000L)
        val ready = viewModel.uiState.awaitState {
            (it.extras.trickplayPreview as? PlaybackTrickplayPreviewUi.Ready)
                ?.timestampMs == 50_000L
        }
        assertEquals(50_000L, ready.extras.trickplayPreview?.timestampMs)
        releaseFirst.complete(TrickplaySpriteFetchResult.Success(byteArrayOf(1, 2, 3)))
        withContext(Dispatchers.Default) { delay(30L) }
        val finalPreview = viewModel.uiState.value.extras.trickplayPreview
        assertTrue(finalPreview is PlaybackTrickplayPreviewUi.Ready)
        assertEquals(50_000L, finalPreview?.timestampMs)
        assertEquals(1, loader.decodeCalls.size)
        assertEquals(3, loader.decodeCalls.single().second.frameIndex)
        viewModel.close()
    }

    @Test
    fun `trickplay manifest and sprite unauthorized route session expiry`() = runTest {
        val manifestGateway = FakePlaybackGateway()
        manifestGateway.trickplayHandler = { throw MarinerError.Unauthorized() }
        val manifestSession = FakeSessionGateway()
        val manifestEngine = FakePlaybackEngine()
        val manifestViewModel = createPlaybackViewModel(
            context = context,
            gateway = manifestGateway,
            session = manifestSession,
            engine = manifestEngine
        )
        manifestViewModel.load("item-1", "Manifest")
        awaitCondition { manifestSession.unauthorizedCalls == 1 }
        assertNull(manifestSession.session.value)
        manifestViewModel.close()

        val spriteGateway = FakePlaybackGateway()
        spriteGateway.trickplayHandler = { sampleTrickplayManifest() }
        spriteGateway.spriteFetchHandler = { TrickplaySpriteFetchResult.Unauthorized }
        val spriteSession = FakeSessionGateway()
        val spriteEngine = FakePlaybackEngine()
        val spriteViewModel = createPlaybackViewModel(
            context = context,
            gateway = spriteGateway,
            session = spriteSession,
            engine = spriteEngine
        )
        spriteViewModel.load("item-1", "Sprite")
        awaitCondition { spriteEngine.prepares.size == 1 }
        spriteEngine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { spriteViewModel.uiState.value.extras.trickplayAvailable }
        spriteViewModel.previewTrickplay(10_000L)
        awaitCondition { spriteSession.unauthorizedCalls == 1 }
        assertNull(spriteSession.session.value)
        spriteViewModel.close()
    }

    @Test
    fun `clear preview cancels in flight fetch and close releases loader`() = runTest {
        val gateway = FakePlaybackGateway()
        gateway.trickplayHandler = { sampleTrickplayManifest() }
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<TrickplaySpriteFetchResult>()
        gateway.spriteFetchHandler = {
            started.complete(Unit)
            release.await()
        }
        val loader = FakeTrickplayImageLoader()
        val engine = FakePlaybackEngine()
        val viewModel = createPlaybackViewModel(
            context = context,
            gateway = gateway,
            engine = engine,
            trickplayImageLoader = loader
        )
        viewModel.load("item-1", "Arrival")
        awaitCondition { engine.prepares.size == 1 }
        engine.emit(PlaybackEngineEvent.Ready)
        awaitCondition { viewModel.uiState.value.extras.trickplayAvailable }
        viewModel.previewTrickplay(10_000L)
        awaitCondition { started.isCompleted }
        viewModel.clearTrickplayPreview()
        assertNull(viewModel.uiState.value.extras.trickplayPreview)
        release.complete(TrickplaySpriteFetchResult.Success(byteArrayOf(1)))
        withContext(Dispatchers.Default) { delay(30L) }
        assertNull(viewModel.uiState.value.extras.trickplayPreview)
        assertTrue(loader.decodeCalls.isEmpty())
        val releasesBeforeClose = loader.releaseCount
        viewModel.close()
        assertTrue(loader.releaseCount > releasesBeforeClose)
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h640dp")
class AndroidTrickplayImageLoaderTest {
    @Test
    fun `decodes and crops sprite tile and rejects invalid bounds`() {
        val sprite = Bitmap.createBitmap(4, 2, Bitmap.Config.ARGB_8888)
        sprite.setPixel(1, 1, Color.RED)
        sprite.setPixel(2, 1, Color.GREEN)
        val bytes = ByteArrayOutputStream().use { out ->
            sprite.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        }
        val loader = AndroidTrickplayImageLoader()
        val cropped = loader.decodeTile(
            bytes,
            PlaybackTrickplayTile(1, 10.0, 0, 1, 1, 1, 2, 1)
        )
        assertNotNull(cropped)
        val bitmap = requireNotNull(cropped).asAndroidBitmap()
        assertEquals(2, bitmap.width)
        assertEquals(1, bitmap.height)
        assertEquals(Color.RED, bitmap.getPixel(0, 0))
        assertEquals(Color.GREEN, bitmap.getPixel(1, 0))
        assertNull(
            loader.decodeTile(bytes, PlaybackTrickplayTile(0, 0.0, 0, 0, 3, 0, 4, 1))
        )
        assertNull(
            loader.decodeTile(byteArrayOf(1, 2, 3), PlaybackTrickplayTile(0, 0.0, 0, 0, 0, 0, 1, 1))
        )
        loader.release()
        sprite.recycle()
    }
}
