package blue.mariner.mariner.account

import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionNotice
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
internal class AccountEditorTest : AccountViewModelFixture() {
    @Test
    fun `profile update trims preserves avatar clears errors and reports success`() {
        val gate = CompletableDeferred<Unit>()
        gateway.profileHandler = { name, avatar ->
            gate.await()
            sampleProfile(
                displayName = name,
                kind = "kid",
                avatarKey = avatar,
                maxContentRating = "PG"
            )
        }
        settle()

        viewModel.onDisplayNameChange("  ")
        viewModel.saveProfile()
        assertEquals(
            context.getString(R.string.account_profileNameRequired),
            viewModel.uiState.value.profileError
        )
        assertTrue(gateway.profileCalls.isEmpty())

        viewModel.onDisplayNameChange("  Renamed  ")
        viewModel.saveProfile()
        settle()
        assertTrue(viewModel.uiState.value.isSavingProfile)
        assertNull(viewModel.uiState.value.profileError)
        viewModel.saveProfile()
        assertEquals(1, gateway.profileCalls.size)
        gate.complete(Unit)

        val saved = settle()
        assertFalse(saved.isSavingProfile)
        assertEquals("Renamed", saved.profile?.displayName)
        assertEquals("Renamed", saved.editDisplayName)
        assertEquals("12-1", saved.profile?.avatarKey)
        assertEquals(context.getString(R.string.account_kindKid), saved.profile?.personaLabel)
        assertEquals("PG", saved.profile?.contentLimitLabel)
        assertEquals(
            context.getString(R.string.account_profileSaved),
            saved.profileNotice
        )
        assertEquals(listOf("Renamed" to "12-1"), gateway.profileCalls)

        viewModel.onDisplayNameChange("Changed")
        viewModel.resetEditProfile()
        assertEquals("Renamed", viewModel.uiState.value.editDisplayName)
        assertNull(viewModel.uiState.value.profileNotice)
    }

    @Test
    fun `profile maps validation network and 422 errors and routes 401 expiry once`() {
        gateway.profileHandler = { _, _ ->
            throw MarinerError.Server(422, "bad avatar", "unprocessable_entity")
        }
        settle()
        viewModel.onDisplayNameChange("Renamed")

        viewModel.saveProfile()
        val invalid = settle()
        assertEquals(context.getString(R.string.account_profileInvalid), invalid.profileError)

        viewModel.onDisplayNameChange("Again")
        assertNull(viewModel.uiState.value.profileError)
        gateway.profileHandler = { _, _ -> throw MarinerError.Network(IOException("offline")) }
        viewModel.saveProfile()
        val offline = settle()
        assertEquals(context.getString(R.string.errors_offline), offline.profileError)

        gateway.profileHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onDisplayNameChange("Expired")
        viewModel.saveProfile()
        assertExpired()
    }

    @Test
    fun `password validation prevents writes and success clears both fields`() {
        val gate = CompletableDeferred<Unit>()
        gateway.passwordHandler = { _, _ ->
            gate.await()
            blue.mariner.mariner.core.api.ChangePasswordResponse("password_changed")
        }
        settle()

        viewModel.changePassword()
        assertEquals(
            context.getString(R.string.account_passwordRequired),
            viewModel.uiState.value.passwordError
        )
        assertTrue(gateway.passwordCalls.isEmpty())

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("short")
        viewModel.changePassword()
        assertEquals(
            context.getString(R.string.account_passwordTooShort),
            viewModel.uiState.value.passwordError
        )
        assertTrue(gateway.passwordCalls.isEmpty())

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("newpass12")
        viewModel.changePassword()
        settle()
        assertTrue(viewModel.uiState.value.isChangingPassword)
        viewModel.changePassword()
        assertEquals(1, gateway.passwordCalls.size)
        gate.complete(Unit)

        val changed = settle()
        assertFalse(changed.isChangingPassword)
        assertEquals(AccountPasswordForm(), changed.password)
        assertEquals(
            context.getString(R.string.account_passwordChanged),
            changed.passwordNotice
        )
        assertNull(changed.passwordError)
        assertEquals(listOf("current" to "newpass12"), gateway.passwordCalls)
    }

    @Test
    fun `password failures retain both fields without expiring a valid session`() {
        settle()
        val cases = listOf(
            MarinerError.Server(401, "invalid username or password", "unauthorized") to
                R.string.account_wrongPassword,
            MarinerError.Server(401, "mot de passe actuel incorrect", "unauthorized") to
                R.string.account_wrongPassword,
            MarinerError.Server(422, "too short") to R.string.account_passwordTooShort,
            MarinerError.Server(429, "slow") to R.string.errors_rateLimited,
            MarinerError.Network(IOException("probe offline")) to R.string.errors_offline,
            MarinerError.Server(500, "boom") to R.string.account_passwordFailed
        )
        cases.forEach { (error, expected) ->
            gateway.passwordHandler = { _, _ -> throw error }
            viewModel.onCurrentPasswordChange("wrong")
            viewModel.onNewPasswordChange("newpass12")
            viewModel.changePassword()
            val failed = settle()
            assertFalse(failed.isChangingPassword)
            assertEquals(context.getString(expected), failed.passwordError)
            assertEquals(AccountPasswordForm("wrong", "newpass12"), failed.password)
            assertNull(failed.passwordNotice)
            assertEquals(0, session.unauthorizedCalls)
            assertTrue(session.session.value != null)
        }

        gateway.passwordHandler = { _, _ -> throw MarinerError.Unauthorized() }
        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("nextpass")
        viewModel.changePassword()
        assertExpired()
    }

    @Test
    fun `profile persistence failure surfaces warning instead of success notice`() {
        gateway.profileHandler = { name, avatar ->
            session.noticeState.value = SessionNotice.SessionNotSaved
            sampleProfile(displayName = name, avatarKey = avatar)
        }
        settle()

        viewModel.onDisplayNameChange("Renamed")
        viewModel.saveProfile()

        val saved = settle()
        assertFalse(saved.isSavingProfile)
        assertEquals("Renamed", saved.profile?.displayName)
        assertEquals(
            context.getString(R.string.account_profileNotStored),
            saved.profileError
        )
        assertNull(saved.profileNotice)
        assertTrue(session.session.value != null)
    }

    @Test
    fun `password change reloads loaded devices and sessions after success`() {
        gateway.devicesHandler = {
            listOf(sampleDevice(id = "device-${gateway.devicesCalls}"))
        }
        sessionsBeforeAndAfterRevoke()
        settle()
        assertEquals(1, gateway.devicesCalls)
        assertEquals(1, gateway.sessionsCalls)

        viewModel.onCurrentPasswordChange("current")
        viewModel.onNewPasswordChange("newpass12")
        viewModel.changePassword()

        val reloaded = settle()
        assertFalse(reloaded.isChangingPassword)
        assertTrue(reloaded.passwordNotice != null)
        assertFalse(reloaded.sessionsLoading)
        assertFalse(reloaded.devicesLoading)
        assertEquals(2, gateway.devicesCalls)
        assertEquals(2, gateway.sessionsCalls)
        assertEquals(listOf("current"), reloaded.sessions.map { it.id })
        assertEquals(listOf("device-2"), reloaded.devices.map { it.id })
    }
}
