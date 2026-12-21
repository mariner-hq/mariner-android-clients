package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf

/** WorkManager worker delegating to the injected runtime seam. */
class OfflineDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val request = DownloadWorkRequest.fromWorkData(inputData)
            ?: return Result.failure(errorData(ERROR_INVALID_REQUEST))
        val runtime = DownloadWorkRuntimeRegistry.current()
            ?: return Result.failure(errorData(ERROR_RUNTIME_UNAVAILABLE))
        val outcome = DownloadWorkExecutor(runtime) { isStopped }.execute(request)
        return when (outcome) {
            is DownloadWorkOutcome.Completed -> Result.success()
            is DownloadWorkOutcome.Retry -> Result.retry()
            is DownloadWorkOutcome.Failed -> Result.failure(errorData(outcome.errorCode))
            is DownloadWorkOutcome.StaleSession -> Result.failure(errorData(outcome.errorCode))
        }
    }

    companion object {
        const val KEY_ERROR_CODE = "error_code"
        private const val ERROR_INVALID_REQUEST = "invalid_request"
        private const val ERROR_RUNTIME_UNAVAILABLE = "runtime_unavailable"

        internal fun errorData(errorCode: String): Data = workDataOf(KEY_ERROR_CODE to errorCode)
    }
}
