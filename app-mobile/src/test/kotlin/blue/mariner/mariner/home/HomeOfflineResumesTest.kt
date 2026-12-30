package blue.mariner.mariner.home

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.OfflinePlaybackStateEntity
import blue.mariner.mariner.downloads.sampleDownloadEntity
import blue.mariner.mariner.downloads.sampleLocalCopy
import blue.mariner.mariner.offline.OfflineAccountIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class HomeOfflineResumesTest : HomeViewModelFixture() {
    @get:Rule
    val folder = TemporaryFolder()

    private val viewer by lazy { requireNotNull(session.session.value) }
    private val key by lazy { requireNotNull(OfflineAccountIdentity.from(viewer)) }
    private val row by lazy { sampleDownloadEntity(serverKey = key.serverKey) }
    private val copy by lazy {
        sampleLocalCopy(
            file = folder.newFile().apply { writeText("video") },
            serverKey = key.serverKey
        ).copy(
            resume = OfflinePlaybackStateEntity(
                key.serverKey,
                key.accountId,
                row.itemId,
                positionSeconds = 120.0,
                durationSeconds = 600.0,
                updatedAt = 10L
            )
        )
    }

    private suspend fun awaitCards(count: Int): List<HomeCard> {
        val state = viewModel.awaitState {
            it is HomeState.Error && it.connectivityFailure && it.offlineResumes.size == count
        }
        return (state.state as HomeState.Error).offlineResumes
    }

    @Test
    fun `visible offline Home validates once per item newest first`() = runTest {
        disconnected = true
        val ids = listOf("later", "done", "wrong", "expired", "missing", "zero", "invalid", "size")
        downloads.rows.value = listOf(
            row,
            row,
            row.copy(itemId = "other", accountId = "other"),
            row.copy(itemId = "other-server", serverKey = "elsewhere"),
            row.copy(itemId = "deleted", deletionRequestedAt = 1),
            row.copy(itemId = "queued", localState = DownloadLocalState.QUEUED)
        ) + ids.map { row.copy(itemId = it, title = it) }
        downloads.localCopyHandler = { _, id ->
            val resume = requireNotNull(copy.resume).copy(itemId = id)
            val local = copy.copy(itemId = id, resume = resume)
            when (id) {
                "later" -> local.copy(resume = resume.copy(updatedAt = 20))
                "done" -> local.copy(resume = resume.copy(completed = true))
                "wrong" -> local.copy(resume = resume.copy(accountId = "other"))
                "expired" -> local.copy(expiresAt = 1)
                "missing" -> null
                "zero" -> local.copy(resume = resume.copy(positionSeconds = 0.0))
                "invalid" -> local.copy(resume = resume.copy(durationSeconds = Double.NaN))
                "size" -> local.copy(sizeBytes = 100)
                else -> local
            }
        }
        awaitCards(0)
        assertTrue(downloads.observeSessions.isEmpty())
        viewModel.onVisible()
        val cards = awaitCards(2)
        assertEquals(listOf("later", row.itemId), cards.map { it.id })
        assertEquals(row.title, cards.last().title)
        assertEquals(0.2f, cards.last().progress)
        assertTrue(cards.all { it.isPlayable && !it.canStartParty })
        assertEquals(listOf(row.itemId) + ids, downloads.localCopyCalls.map { it.second })
        assertEquals(0, server.requestCount)
        assertTrue(downloads.syncRequests.isEmpty())
    }

    @Test
    fun `purge and viewer changes withdraw resumes and returning rechecks local progress`() =
        runTest {
            disconnected = true
            val purge = MutableStateFlow(false)
            downloads.observePendingPurgeProvider = { purge }
            downloads.rows.value = listOf(row)
            downloads.localCopyHandler = { _, _ -> copy }
            viewModel.onVisible()
            awaitCards(1)
            purge.value = true
            awaitCards(0)
            purge.value = false
            awaitCards(1)
            viewModel.onHidden()
            awaitCards(0)
            downloads.localCopyHandler = { _, _ ->
                copy.copy(resume = requireNotNull(copy.resume).copy(positionSeconds = 240.0))
            }
            viewModel.onVisible()
            assertEquals(240.0, awaitCards(1).single().positionSeconds)
            downloads.rows.value = emptyList()
            awaitCards(0)
            downloads.rows.value = listOf(row)
            awaitCards(1)
            switchAccount()
            awaitCards(0)
            assertTrue(downloads.localCopyCalls.all { it.first == viewer })
        }

    @Test
    fun `restriction and successful retry discard fallback and retain the valid server feed`() =
        runTest {
            disconnected = true
            downloads.rows.value = listOf(row)
            downloads.localCopyHandler = { _, _ -> copy }
            viewModel.onVisible()
            awaitCards(1)
            disconnected = false
            server.enqueue(jsonResponse(403, "{}"))
            viewModel.retry()
            viewModel.awaitState { it is HomeState.Error && !it.connectivityFailure }
            assertEquals(1, downloads.observeSessions.size)
            server.enqueue(jsonResponse(200, "{}"))
            viewModel.retry()
            viewModel.awaitState { it is HomeState.Loaded }
            disconnected = true
            viewModel.refresh()
            val retained = viewModel.awaitState {
                it is HomeState.Loaded && it.refreshError != null
            }
            assertTrue((retained.state as HomeState.Loaded).content.continueWatching.isEmpty())
            assertEquals(1, downloads.observeSessions.size)
            assertEquals(2, server.requestCount)
        }
}
