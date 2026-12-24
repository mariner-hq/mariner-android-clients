package blue.mariner.mariner.theme

import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.ThemeCachePreferences
import blue.mariner.mariner.core.session.theme.ThemeCoordinator
import blue.mariner.mariner.error.MarinerErrorMessages
import blue.mariner.mariner.session.SessionGateway
import kotlinx.coroutines.CoroutineScope

class ThemeRepository private constructor(private val coordinator: ThemeCoordinator) :
    ThemeStore by coordinator {
    constructor(
        themeGateway: ThemeGateway,
        sessionGateway: SessionGateway,
        errorMessages: MarinerErrorMessages,
        cachePreferences: ThemeCachePreferences,
        scope: CoroutineScope
    ) : this(
        ThemeCoordinator(
            themeGateway,
            sessionGateway,
            errorMessages,
            cachePreferences,
            MarinerThemeRuntime::apply,
            MarinerThemeRuntime::reset,
            scope
        )
    )

    internal val hasCachedOwner: Boolean get() = coordinator.hasCachedOwner
}
