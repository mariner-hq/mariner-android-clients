package blue.mariner.mariner.home

import blue.mariner.mariner.core.offline.DownloadLocalState
import blue.mariner.mariner.core.offline.OfflineDownloadEntity
import blue.mariner.mariner.core.session.Session
import blue.mariner.mariner.offline.OfflineAccountIdentity
import blue.mariner.mariner.offline.OfflineDownloadsGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/** Only observed while Home is visible without a server feed after a network failure. */
internal fun OfflineDownloadsGateway.homeOfflineResumes(session: Session): Flow<List<HomeCard>> =
    channelFlow<List<HomeCard>> {
        val owner = OfflineAccountIdentity.from(session) ?: return@channelFlow
        combine(observePendingPurge(session), observeDownloads(session)) { purging, rows ->
            if (purging) return@combine emptyList()
            rows.filter {
                it.serverKey == owner.serverKey &&
                    it.accountId == owner.accountId &&
                    it.localState == DownloadLocalState.READY &&
                    it.deletionRequestedAt == null &&
                    it.itemId.isNotBlank() &&
                    it.title.isNotBlank()
            }.distinctBy { it.itemId }
        }.distinctUntilChanged().collectLatest { rows ->
            // Withdraw old titles before validating a changed catalogue.
            send(emptyList())
            val entries = rows.mapNotNull { row -> resumeEntry(session, row) }
                .sortedWith(compareByDescending<ResumeEntry> { it.updatedAt }.thenBy { it.card.id })
            if (entries.isEmpty() || pendingPurge(session)) return@collectLatest
            // Expire cards at their deadlines without polling Room or the server.
            var now = System.currentTimeMillis()
            while (true) {
                val active = entries.filter { it.expiresAt == null || it.expiresAt > now }
                send(active.map { it.card })
                val next = active.mapNotNull { it.expiresAt }.minOrNull() ?: break
                delay(next - now)
                now = System.currentTimeMillis()
            }
        }
    }.buffer(0).flowOn(Dispatchers.IO).catch { error ->
        if (error is CancellationException || error !is Exception) throw error
        // Keep Home's original retry and Downloads actions if local storage is unavailable.
        emit(emptyList())
    }

private data class ResumeEntry(val card: HomeCard, val updatedAt: Long, val expiresAt: Long?)

private suspend fun OfflineDownloadsGateway.resumeEntry(
    session: Session,
    row: OfflineDownloadEntity
): ResumeEntry? {
    val copy = localCopy(session, row.itemId) ?: return null
    val resume = copy.resume ?: return null
    if (copy.serverKey != row.serverKey ||
        copy.accountId != row.accountId ||
        copy.itemId != row.itemId ||
        copy.downloadId != row.downloadId ||
        resume.serverKey != row.serverKey ||
        resume.accountId != row.accountId ||
        resume.itemId != row.itemId ||
        resume.completed
    ) {
        return null
    }
    val duration = resume.durationSeconds?.takeIf { it.isFinite() && it > 0 } ?: return null
    val position = resume.positionSeconds
    if (!position.isFinite() || position <= 0 || position >= duration) return null
    val size = copy.file.length()
    if (!copy.file.isFile || size <= 0) return null
    if (copy.sizeBytes > 0 && size != copy.sizeBytes) return null
    return ResumeEntry(
        card = HomeCard(
            id = row.itemId,
            title = row.title.trim(),
            destination = HomeCardDestination.Item,
            progress = (position / duration).toFloat(),
            durationSeconds = duration,
            positionSeconds = position
        ),
        updatedAt = resume.updatedAt,
        expiresAt = copy.expiresAt
    )
}
