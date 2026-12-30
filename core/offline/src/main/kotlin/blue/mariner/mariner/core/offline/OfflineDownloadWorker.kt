package blue.mariner.mariner.core.offline

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import androidx.work.workDataOf

/** WorkManager worker delegating to the injected runtime seam. */
class OfflineDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = runWork(
        runtimeProvider = DownloadWorkRuntimeRegistry::current,
        input = inputData,
        isCancelled = { isStopped }
    )

    companion object {
        const val KEY_ERROR_CODE = "error_code"
        private const val ERROR_INVALID_REQUEST = "invalid_request"

        internal suspend fun runWork(
            runtimeProvider: () -> DownloadWorkRuntime?,
            input: Data,
            isCancelled: () -> Boolean
        ): Result {
            val request = DownloadWorkRequest.fromWorkData(input)
                ?: return Result.failure(errorData(ERROR_INVALID_REQUEST))
            val runtime = runtimeProvider() ?: return Result.retry()
            val outcome = DownloadWorkExecutor(runtime) { isCancelled() }.execute(request)
            return when (outcome) {
                is DownloadWorkOutcome.Completed -> {
                    runtime.onCopyReady(request)
                    Result.success()
                }
                is DownloadWorkOutcome.Retry -> Result.retry()
                is DownloadWorkOutcome.Failed -> Result.failure(errorData(outcome.errorCode))
                is DownloadWorkOutcome.StaleSession -> {
                    Result.failure(errorData(outcome.errorCode))
                }
            }
        }

        internal fun errorData(errorCode: String): Data = workDataOf(KEY_ERROR_CODE to errorCode)
    }
}
