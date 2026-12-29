package blue.mariner.mariner.account

import android.content.Context
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.MarinerError
import blue.mariner.mariner.core.session.SessionNotice
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

internal class AccountEditor(
    private val requests: AccountRequests,
    private val state: MutableStateFlow<AccountUiState>,
    private val gateway: AccountGateway,
    private val sessions: SessionGateway,
    private val mapper: AccountUiMapper,
    private val errors: MarinerErrorMessages,
    private val context: Context
) {
    fun saveProfile() {
        val current = state.value
        if (!requests.isCurrent || current.isSavingProfile) return
        val name = current.editDisplayName.trim()
        if (name.isEmpty()) {
            state.update {
                it.copy(
                    profileError = context.getString(R.string.account_profileNameRequired),
                    profileNotice = null
                )
            }
            return
        }
        val avatar = current.profile?.avatarKey ?: sessions.session.value?.avatarKey
        state.update { it.copy(isSavingProfile = true, profileError = null, profileNotice = null) }
        requests.submit(
            request = { gateway.updateProfile(name, avatar) },
            failure = { error ->
                state.update {
                    it.copy(
                        isSavingProfile = false,
                        profileError = error?.let(errors::accountProfileMessage)
                    )
                }
            }
        ) { updated ->
            val warning = persistenceWarning()
            state.update { currentState ->
                currentState.copy(
                    profile = currentState.profile?.let { mapper.applyProfile(it, updated) },
                    editDisplayName = updated.displayName.trim().ifEmpty {
                        currentState.editDisplayName
                    },
                    isSavingProfile = false,
                    profileError = warning,
                    profileNotice = if (warning == null) {
                        context.getString(R.string.account_profileSaved)
                    } else {
                        null
                    }
                )
            }
        }
    }

    fun selectAvatar(key: String?) {
        val current = state.value
        if (!requests.isCurrent || current.isSavingAvatar) return
        val session = sessions.session.value ?: return
        val normalized = key?.let { AvatarCatalog.normalizedKey(it) ?: return }
        val name = current.profile?.displayName?.trim()?.takeIf(String::isNotEmpty)
            ?: session.effectiveDisplayName
        state.update { it.copy(isSavingAvatar = true, avatarError = null) }
        requests.submit(
            request = {
                try {
                    gateway.updateProfile(name, normalized)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: MarinerError) {
                    throw error
                } catch (error: Exception) {
                    throw MarinerError.Decoding(error)
                }
            },
            failure = { error ->
                state.update {
                    it.copy(
                        isSavingAvatar = false,
                        avatarError = error?.let(errors::accountProfileMessage)
                    )
                }
            }
        ) { updated ->
            val warning = persistenceWarning()
            state.update {
                val mapped = mapper.applyProfile(it.profile ?: mapper.mapProfile(session), updated)
                it.copy(
                    profile = mapped,
                    editDisplayName = if (it.editDisplayName == it.profile?.displayName) {
                        mapped.displayName
                    } else {
                        it.editDisplayName
                    },
                    isSavingAvatar = false,
                    isAvatarPickerOpen = warning != null && it.isAvatarPickerOpen,
                    avatarError = warning
                )
            }
        }
    }

    private fun persistenceWarning(): String? = when (sessions.notice.value) {
        SessionNotice.SessionNotSaved,
        SessionNotice.SessionRestoreFailed -> context.getString(R.string.account_profileNotStored)
        else -> null
    }

    fun changePassword(onChanged: () -> Unit) {
        val current = state.value
        if (!requests.isCurrent || current.isChangingPassword) return
        val form = current.password
        val validation = when {
            !form.hasInput -> R.string.account_passwordRequired
            form.next.length < MIN_PASSWORD_LENGTH -> R.string.account_passwordTooShort
            else -> null
        }
        if (validation != null) {
            state.update {
                it.copy(passwordError = context.getString(validation), passwordNotice = null)
            }
            return
        }
        state.update {
            it.copy(isChangingPassword = true, passwordError = null, passwordNotice = null)
        }
        requests.submit(
            request = { gateway.changePassword(form.current, form.next) },
            failure = { error ->
                state.update {
                    it.copy(
                        isChangingPassword = false,
                        passwordError = error?.let(errors::accountPasswordMessage)
                    )
                }
            }
        ) {
            state.update {
                it.copy(
                    password = AccountPasswordForm(),
                    isChangingPassword = false,
                    passwordError = null,
                    passwordNotice = context.getString(R.string.account_passwordChanged)
                )
            }
            onChanged()
        }
    }

    private companion object {
        const val MIN_PASSWORD_LENGTH = 8
    }
}
