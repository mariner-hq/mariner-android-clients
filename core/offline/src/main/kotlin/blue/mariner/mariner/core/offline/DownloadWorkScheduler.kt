package blue.mariner.mariner.core.offline

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import java.util.UUID

/** Narrow seam over WorkManager enqueue and cancellation calls. */
interface DownloadWorkScheduler {
    fun enqueueUnique(name: String, policy: ExistingWorkPolicy, request: OneTimeWorkRequest): UUID

    fun cancelUnique(name: String)

    fun cancelByTag(tag: String)

    fun prune()
}
