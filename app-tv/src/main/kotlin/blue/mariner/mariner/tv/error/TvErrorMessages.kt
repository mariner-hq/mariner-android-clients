package blue.mariner.mariner.tv.error

import android.content.Context
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.theme.ThemeMessages
import blue.mariner.mariner.tv.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.net.ssl.SSLException

/** Maps typed boundary errors to plain localized TV text without protocol details. */
class TvErrorMessages @Inject constructor(@ApplicationContext private val context: Context) :
    ThemeMessages {
    fun loginMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.tvErrors_invalidCredentialsFallback)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvErrors_requestFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvErrors_requestFailed)
    }

    fun sessionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.tvLogin_sessionExpired)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvErrors_requestFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvErrors_requestFailed)
    }

    fun unexpectedMessage(): String = context.getString(R.string.tvErrors_requestFailed)

    fun accountProfileMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.tvLogin_sessionExpired)
            422 -> context.getString(R.string.tvAccount_profileInvalid)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvAccount_profileFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvAccount_profileFailed)
    }

    override fun themeCatalogMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.tvLogin_sessionExpired)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvAccount_themeLoadError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvAccount_themeLoadError)
    }

    override fun themeSelectionMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            401 -> context.getString(R.string.tvLogin_sessionExpired)
            422 -> context.getString(R.string.tvAccount_themeSaveError)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvAccount_themeSaveError)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvAccount_themeSaveError)
    }

    override fun themeCatalogFallbackMessage(): String =
        context.getString(R.string.tvAccount_themeLoadError)

    override fun themeSelectionFallbackMessage(): String =
        context.getString(R.string.tvAccount_themeSaveError)

    fun accountProfileFallbackMessage(): String =
        context.getString(R.string.tvAccount_profileFailed)

    fun playbackMessage(error: MarinerError): String = when (error) {
        is MarinerError.InvalidServerAddress -> context.getString(R.string.tvLogin_invalidServer)
        is MarinerError.Unauthorized -> context.getString(R.string.tvLogin_sessionExpired)
        is MarinerError.Server -> when (error.statusCode) {
            404, 416 -> context.getString(R.string.tvPlayback_errorUnavailable)
            422 -> context.getString(R.string.tvPlayback_errorNotPlayable)
            429 -> context.getString(R.string.tvErrors_rateLimited)
            else -> context.getString(R.string.tvErrors_requestFailed)
        }
        is MarinerError.Network -> networkMessage(error.cause)
        is MarinerError.Decoding -> context.getString(R.string.tvErrors_requestFailed)
    }

    private fun networkMessage(cause: Throwable): String {
        val chain = generateSequence(cause) { it.cause }.take(MAX_CAUSE_DEPTH).toList()
        return when {
            chain.any { it is SocketTimeoutException } ->
                context.getString(R.string.tvErrors_timeout)
            chain.any { it is SSLException } ->
                context.getString(R.string.tvErrors_tlsHint)
            chain.any { it is UnknownHostException } ->
                context.getString(R.string.tvErrors_connect)
            chain.any { it is ConnectException } ->
                context.getString(R.string.tvErrors_connect)
            else -> context.getString(R.string.tvErrors_offline)
        }
    }

    private companion object {
        const val MAX_CAUSE_DEPTH = 12
    }
}
