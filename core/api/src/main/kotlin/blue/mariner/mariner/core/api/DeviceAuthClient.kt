package blue.mariner.mariner.core.api

import java.io.IOException
import kotlinx.serialization.SerializationException
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit

internal class DeviceAuthClient(
    retrofit: Retrofit,
    anonymousClient: OkHttpClient,
    scopedClient: OkHttpClient
) {
    private val base = retrofit.baseUrl()
    private val anonymous by lazy { DeviceAuthTransport.service(retrofit, anonymousClient) }
    private val confirmed by lazy { DeviceAuthTransport.service(retrofit, scopedClient) }

    suspend fun startDeviceSignIn(): DeviceChallenge {
        val start = request { anonymous.startDeviceSignIn() }.body() ?: invalidResponse()
        if (start.deviceCode.isBlank() ||
            start.userCode.isBlank() ||
            start.userCode.contains(start.deviceCode) ||
            start.verificationUri != "/connect" ||
            start.interval !in 1..Long.MAX_VALUE / 1000 ||
            start.expiresIn !in 1..Long.MAX_VALUE / 1000
        ) {
            invalidResponse()
        }
        val verificationUrl = checkNotNull(base.resolve(start.verificationUri.drop(1)))
        return DeviceChallenge(
            start.userCode,
            verificationUrl.toString(),
            start.expiresIn,
            start.interval
        ) {
            pollDeviceSignIn(DevicePoll(start.deviceCode))
        }
    }

    private suspend fun pollDeviceSignIn(poll: DevicePoll): DevicePollResult {
        val response = request(allowedStatuses = setOf(400, 429)) {
            anonymous.pollDeviceSignIn(poll)
        }
        return response.body().use { body ->
            when (response.code()) {
                202 -> DevicePollResult.Pending
                400 -> DevicePollResult.DeniedOrExpired
                429 -> DevicePollResult.Throttled(response.retryDelay())
                200 -> {
                    val auth = try {
                        val payload = body?.string() ?: invalidResponse()
                        MarinerJson.decodeFromString<AuthResponse>(payload)
                    } catch (_: SerializationException) {
                        invalidResponse()
                    } catch (error: IOException) {
                        throw MarinerError.Network(error)
                    }
                    if (auth.token.isBlank() || auth.user.id.isBlank()) invalidResponse()
                    // Redemption registers the device server-side and issues only a bearer.
                    DevicePollResult.Redeemed(LoginResult(auth, deviceToken = null))
                }
                else -> invalidResponse()
            }
        }
    }

    suspend fun decideDevice(userCode: String, expectedUserId: String, approve: Boolean) {
        require(userCode.isNotBlank() && expectedUserId.isNotBlank())
        val decision = DeviceDecision(userCode, expectedUserId, approve)
        confirm { confirmed.decideDevice(decision) }
    }

    suspend fun logoutEverywhere(expectedUserId: String) {
        require(expectedUserId.isNotBlank())
        confirm { confirmed.logoutEverywhere(expectedUserId) }
    }

    private suspend fun confirm(call: suspend () -> Response<ResponseBody>) {
        val response = request(authenticated = true, call = call)
        response.body()?.close()
        if (response.code() != 204) invalidResponse()
    }

    // Neither raw JSON from decoding exceptions nor echoed codes may reach callers.
    private suspend fun <T> request(
        authenticated: Boolean = false,
        allowedStatuses: Set<Int> = emptySet(),
        call: suspend () -> Response<T>
    ): Response<T> {
        val response = try {
            call()
        } catch (_: SerializationException) {
            invalidResponse()
        } catch (error: IOException) {
            throw MarinerError.Network(error)
        }
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            if (response.code() in allowedStatuses) return response
            if (authenticated && response.code() == 401) throw MarinerError.Unauthorized()
            throw MarinerError.Server(response.code(), retryAfterSeconds = response.retryDelay())
        }
        return response
    }

    private fun Response<*>.retryDelay(): Int? = when (code()) {
        429, 503 -> parseRetryAfterSeconds(headers()["Retry-After"])
        else -> null
    }

    private fun invalidResponse(): Nothing =
        throw MarinerError.Decoding(SerializationException("Invalid device response"))
}
