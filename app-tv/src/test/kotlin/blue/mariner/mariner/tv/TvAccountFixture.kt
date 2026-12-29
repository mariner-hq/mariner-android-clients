package blue.mariner.mariner.tv

import android.content.Context
import blue.mariner.mariner.tv.account.TvAccountMapper
import blue.mariner.mariner.tv.account.TvAccountViewModel
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
import blue.mariner.mariner.tv.theme.TvThemeStore

internal fun accountProfile(avatarKey: String? = null, displayName: String = "Alex Rivera") =
    TvSignedInProfile(
        displayName = displayName,
        username = "alex",
        serverUrl = "https://media.example.com",
        isAdmin = false,
        personaKind = "standard",
        maxContentRating = null,
        avatarKey = avatarKey
    )

internal fun createAccountViewModel(
    context: Context,
    gateway: FakeTvAccountGateway = FakeTvAccountGateway(),
    session: SessionGateway = FakeTvSessionGateway(),
    themeStore: TvThemeStore = FakeTvThemeStore()
) = TvAccountViewModel(
    accountGateway = gateway,
    sessionGateway = session,
    themeStore = themeStore,
    mapper = TvAccountMapper(),
    errorMessages = TvErrorMessages(context),
    context = context
)
