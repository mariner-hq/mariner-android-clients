package blue.mariner.mariner.core.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetryPolicyTest {
    @Test
    fun `retries only bodyless GET requests below the attempt limit`() {
        val policy = RetryPolicy(maxAttempts = 3, baseDelayMillis = 100)

        assertTrue(policy.allowsRetry("GET", hasBody = false, attempt = 1))
        assertTrue(policy.allowsRetry("GET", hasBody = false, attempt = 2))
        assertFalse(policy.allowsRetry("GET", hasBody = false, attempt = 3))
        assertFalse(policy.allowsRetry("GET", hasBody = true, attempt = 1))
        assertFalse(policy.allowsRetry("POST", hasBody = false, attempt = 1))
    }

    @Test
    fun `clamps attempts, delay base and exponential backoff`() {
        assertEquals(8, RetryPolicy(maxAttempts = 99).maxAttempts)
        assertEquals(1, RetryPolicy(maxAttempts = 0).maxAttempts)
        assertEquals(30_000L, RetryPolicy(baseDelayMillis = 99_999).baseDelayMillis)

        val policy = RetryPolicy(maxAttempts = 8, baseDelayMillis = 250)
        assertEquals(250L, policy.delayMillis(1))
        assertEquals(500L, policy.delayMillis(2))
        assertEquals(30_000L, policy.delayMillis(8))
    }

    @Test
    fun `recognises transient server statuses`() {
        assertTrue(RetryPolicy.isTransientStatus(408))
        assertTrue(RetryPolicy.isTransientStatus(503))
        assertFalse(RetryPolicy.isTransientStatus(404))
        assertFalse(RetryPolicy.isTransientStatus(422))
        assertFalse(RetryPolicy.none.allowsRetry("GET", hasBody = false, attempt = 1))
    }
}
