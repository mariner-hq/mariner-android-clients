package blue.mariner.mariner.tv.theme

import blue.mariner.mariner.core.design.MarinerThemeRuntime
import blue.mariner.mariner.core.session.ThemeCachePreferences
import blue.mariner.mariner.core.session.theme.ThemeCoordinator
import blue.mariner.mariner.tv.error.TvErrorMessages
import blue.mariner.mariner.tv.session.SessionGateway
import kotlinx.coroutines.CoroutineScope

class TvThemeRepository private constructor(private val coordinator: ThemeCoordinator) :
    TvThemeStore by coordinator {
    constructor(
        themeGateway: TvThemeGateway,
        sessionGateway: SessionGateway,
        errorMessages: TvErrorMessages,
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
