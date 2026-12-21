package blue.mariner.mariner.core.session

import blue.mariner.mariner.core.api.AuthResponse
import blue.mariner.mariner.core.api.LoginResult
import blue.mariner.mariner.core.api.User
import blue.mariner.mariner.core.api.UserProfile
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SessionTest {
    @Test
    fun `effective display name uses trimmed display name and falls back to username`() {
        assertEquals("Alex", session(displayName = " Alex ").effectiveDisplayName)
        assertEquals("alex", session(displayName = "   ").effectiveDisplayName)
        assertEquals("alex", session(displayName = null).effectiveDisplayName)
    }

    @Test
    fun `fromLogin maps user identity profile and device token`() {
        val profile = UserProfile(
            id = "profile-1",
            displayName = "Profile Alex",
            kind = "admin",
            avatarKey = "1"
        )
        val user = User(
            id = "user-7",
            username = "alex",
            displayName = null,
            isAdmin = true,
            profile = profile
        )
        val result = LoginResult(
            auth = AuthResponse(token = "session-token", user = user),
            deviceToken = "device-token"
        )

        val created = Session.fromLogin("https://media.example.com/mariner", result)

        assertEquals("https://media.example.com/mariner", created.serverUrl)
        assertEquals("session-token", created.sessionToken)
        assertEquals("device-token", created.deviceToken)
        assertEquals("user-7", created.userId)
        assertEquals("alex", created.username)
        assertEquals("Profile Alex", created.displayName)
        assertEquals("Profile Alex", created.effectiveDisplayName)
        assertEquals("admin", created.profileKind)
        assertEquals(true, created.isAdmin)
        assertFalse(created.toString().contains("session-token"))
        assertFalse(created.toString().contains("device-token"))
    }

    @Test
    fun `legacy persisted session without new identity fields decodes with defaults`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = """
            {
              "serverUrl": "https://media.example.com/mariner",
              "sessionToken": "session-token",
              "deviceToken": "device-token",
              "username": "viewer",
              "isAdmin": false
            }
        """.trimIndent()

        val decoded = json.decodeFromString(Session.serializer(), legacy)

        assertEquals("https://media.example.com/mariner", decoded.serverUrl)
        assertEquals("session-token", decoded.sessionToken)
        assertEquals("device-token", decoded.deviceToken)
        assertEquals("", decoded.userId)
        assertEquals("viewer", decoded.username)
        assertEquals(null, decoded.displayName)
        assertEquals(false, decoded.isAdmin)
        assertEquals("", decoded.profileKind)
        assertEquals("viewer", decoded.effectiveDisplayName)
    }

    private fun session(displayName: String?) = Session(
        serverUrl = "https://media.example.com/mariner",
        sessionToken = "session-token",
        deviceToken = "device-token",
        userId = "user-1",
        username = "alex",
        displayName = displayName,
        isAdmin = false,
        profileKind = "standard"
    )
}
