package blue.mariner.mariner.core.offline

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import java.util.UUID

/** Production scheduler delegating to WorkManager. */
class WorkManagerDownloadScheduler(private val workManager: WorkManager) : DownloadWorkScheduler {
    override fun enqueueUnique(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest
    ): UUID {
        workManager.enqueueUniqueWork(name, policy, request)
        return request.id
    }

    override fun cancelUnique(name: String) {
        workManager.cancelUniqueWork(name)
    }

    override fun cancelByTag(tag: String) {
        workManager.cancelAllWorkByTag(tag)
    }

    override fun prune() {
        workManager.pruneWork()
    }
}
