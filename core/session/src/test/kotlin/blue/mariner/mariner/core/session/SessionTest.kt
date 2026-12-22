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
        assertEquals("profile-1", created.profileId)
        assertEquals("1", created.avatarKey)
        assertEquals(null, created.maxContentRating)
        assertEquals(null, created.themeId)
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
        assertEquals("", decoded.profileId)
        assertEquals(null, decoded.avatarKey)
        assertEquals(null, decoded.maxContentRating)
        assertEquals(null, decoded.themeId)
        assertEquals("viewer", decoded.effectiveDisplayName)
    }

    @Test
    fun `fromLogin maps additive profile fields and updatedWith profile preserves tokens`() {
        val profile = UserProfile(
            id = "profile-9",
            displayName = "Renamed",
            kind = "kid",
            avatarKey = "12-1",
            maxContentRating = "PG",
            themeId = "theme-2"
        )
        val user = User(
            id = "user-9",
            username = "alex",
            displayName = null,
            isAdmin = false,
            profile = profile
        )
        val created = Session.fromLogin(
            "https://media.example.com",
            LoginResult(AuthResponse("token-9", user), "device-9")
        )

        assertEquals("profile-9", created.profileId)
        assertEquals("kid", created.profileKind)
        assertEquals("12-1", created.avatarKey)
        assertEquals("PG", created.maxContentRating)
        assertEquals("theme-2", created.themeId)
        assertEquals("Renamed", created.displayName)

        val updated = created.updatedWith(
            profile.copy(displayName = "Updated", avatarKey = null, maxContentRating = "R")
        )
        assertEquals("Updated", updated.displayName)
        assertEquals("Updated", updated.effectiveDisplayName)
        assertEquals("profile-9", updated.profileId)
        assertEquals(null, updated.avatarKey)
        assertEquals("R", updated.maxContentRating)
        assertEquals("theme-2", updated.themeId)
        assertEquals("token-9", updated.sessionToken)
        assertEquals("device-9", updated.deviceToken)
    }

    @Test
    fun `profile display name takes precedence over account display name on login and refresh`() {
        val profile =
            UserProfile(id = "profile-1", displayName = " Profile Name ", kind = "standard")
        val user = User(
            id = "user-1",
            username = "alex",
            displayName = "Account Name",
            isAdmin = false,
            profile = profile
        )
        val created = Session.fromLogin(
            "https://media.example.com",
            LoginResult(AuthResponse("token", user), null)
        )
        assertEquals("Profile Name", created.displayName)
        assertEquals("Profile Name", created.effectiveDisplayName)

        val refreshed = created.copy(displayName = "Old").updatedWith(user)
        assertEquals("Profile Name", refreshed.displayName)

        val blankProfile = created.updatedWith(
            user.copy(profile = profile.copy(displayName = "   "))
        )
        assertEquals("Account Name", blankProfile.displayName)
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
