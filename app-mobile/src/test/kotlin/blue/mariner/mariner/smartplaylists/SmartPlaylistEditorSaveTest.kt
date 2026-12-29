package blue.mariner.mariner.smartplaylists

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.discovery.sampleSmartPlaylist
import blue.mariner.mariner.discovery.testSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class SmartPlaylistEditorSaveTest : SmartPlaylistEditorFixture() {
    @Test
    fun `late save after account switch cannot close a new draft or signal a change`() = runTest {
        val gate = CompletableDeferred<Unit>()
        gateway.createSmartPlaylistHandler = {
            withContext(NonCancellable) { gate.await() }
            sampleSmartPlaylist(name = it.name, request = it)
        }
        viewModel.load(null, "Old")
        viewModel.save()
        advanceUntilIdle()
        assertEquals("Old", gateway.saveSmartPlaylistCalls.single().request.name)
        session.sessionState.value = testSession(userId = "another")
        advanceUntilIdle()
        viewModel.load(null, "New")
        gate.complete(Unit)
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertEquals("New", state.name)
        assertFalse(state.saving)
        assertFalse(state.saved)
        assertEquals(0L, signal.revision.value)
    }

    @Test
    fun `save validates name creates and updates with preserved rules sorts and busy gating`() =
        runTest {
            viewModel.load(null, null)
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()
            assertTrue(gateway.saveSmartPlaylistCalls.isEmpty())

            viewModel.onNameChange("  New playlist  ")
            viewModel.save()
            assertTrue(viewModel.uiState.value.saving)
            viewModel.save()
            advanceUntilIdle()
            assertEquals(1, gateway.saveSmartPlaylistCalls.size)
            val savedCall = gateway.saveSmartPlaylistCalls.single()
            assertNull(savedCall.id)
            assertEquals("New playlist", savedCall.request.name)
            assertTrue(savedCall.request.sorts.isEmpty())
            assertNull(savedCall.request.rules)
            assertTrue(viewModel.uiState.value.saved)
            assertFalse(viewModel.uiState.value.saving)
            assertEquals(1L, signal.revision.value)

            // Updating an existing playlist preserves opaque rules and unknown sort tokens.
            val opaque = Json.parseToJsonElement("""{"kind":"future","payload":[1,2]}""")
            gateway.smartPlaylistHandler = { id ->
                sampleSmartPlaylist(
                    id = id,
                    name = "Opaque",
                    rules = opaque,
                    sorts = "mystery_sort"
                )
            }
            viewModel.load("p1", "Opaque")
            advanceUntilIdle()
            viewModel.onNameChange("Renamed")
            viewModel.save()
            advanceUntilIdle()
            assertEquals(2, gateway.saveSmartPlaylistCalls.size)
            val updateCall = gateway.saveSmartPlaylistCalls.last()
            assertEquals("p1", updateCall.id)
            assertEquals("Renamed", updateCall.request.name)
            assertEquals(opaque, updateCall.request.rules)
            assertEquals(listOf("mystery_sort"), updateCall.request.sorts)
            assertEquals(2L, signal.revision.value)
        }

    @Test
    fun `save maps 422 invalid rules to localized message and routes unauthorized once`() =
        runTest {
            gateway.createSmartPlaylistHandler = {
                throw MarinerError.Server(422, "invalid rules")
            }
            viewModel.load(null, "Draft")
            advanceUntilIdle()
            viewModel.save()
            advanceUntilIdle()
            val failed = viewModel.uiState.value
            assertEquals(context.getString(R.string.smartPlaylists_saveInvalid), failed.saveError)
            assertFalse(failed.saving)
            assertFalse(failed.saved)

            gateway.createSmartPlaylistHandler = { throw MarinerError.Server(500, "raw") }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                context.getString(R.string.smartPlaylists_saveFailed),
                viewModel.uiState.value.saveError
            )

            gateway.createSmartPlaylistHandler =
                { throw MarinerError.Network(java.io.IOException("offline")) }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(
                context.getString(R.string.errors_offline),
                viewModel.uiState.value.saveError
            )

            gateway.createSmartPlaylistHandler = { throw MarinerError.Unauthorized() }
            viewModel.save()
            advanceUntilIdle()
            assertEquals(1, session.unauthorizedCalls)
        }

    @Test
    fun `saving blocks draft edits and loading another playlist cancels an in-flight save`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            var finished = false
            gateway.createSmartPlaylistHandler = { request ->
                started.complete(Unit)
                gate.await()
                finished = true
                sampleSmartPlaylist(id = "new", name = request.name, request = request)
            }
            viewModel.load(null, "Draft")
            advanceUntilIdle()
            viewModel.onNameChange("Original")
            val draftBefore = viewModel.uiState.value.draft!!
            viewModel.save()
            started.await()
            assertTrue(viewModel.uiState.value.saving)

            viewModel.onNameChange("Edited")
            viewModel.addClause(draftBefore.root.id)
            viewModel.addSort()
            assertEquals("Original", viewModel.uiState.value.name)
            assertEquals(draftBefore, viewModel.uiState.value.draft)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue(finished)
            assertTrue(viewModel.uiState.value.saved)
            assertFalse(viewModel.uiState.value.saving)
            assertEquals("Original", gateway.saveSmartPlaylistCalls.single().request.name)

            val secondGate = CompletableDeferred<Unit>()
            val secondStarted = CompletableDeferred<Unit>()
            var secondFinished = false
            gateway.createSmartPlaylistHandler = { request ->
                secondStarted.complete(Unit)
                secondGate.await()
                secondFinished = true
                sampleSmartPlaylist(id = "cancelled", name = request.name, request = request)
            }
            viewModel.load(null, "First")
            advanceUntilIdle()
            viewModel.onNameChange("Second")
            viewModel.save()
            secondStarted.await()
            viewModel.load(null, "Replacement")
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.saving)
            assertEquals("Replacement", viewModel.uiState.value.name)
            secondGate.complete(Unit)
            advanceUntilIdle()
            assertFalse(secondFinished)
            assertFalse(viewModel.uiState.value.saved)
        }
}
