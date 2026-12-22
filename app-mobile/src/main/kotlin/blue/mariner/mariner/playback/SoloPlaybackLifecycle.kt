package blue.mariner.mariner.playback

import blue.mariner.mariner.core.playback.PlaybackMode

/** The component that owns the active media source and its server-side reader. */
internal enum class PlaybackSourceOwner {
    Direct,
    Local,
    SoloHls
}

/** Position and duration retained while a solo HLS reader is detached. */
internal data class ParkedSoloPlayback(
    val itemId: String,
    val positionMs: Long,
    val durationMs: Long
)

/** Valid source-lifecycle combinations for mobile solo playback. */
internal sealed interface SoloPlaybackLifecycleState {
    val backgrounded: Boolean

    data class Disengaged(override val backgrounded: Boolean, val playIntent: Boolean) :
        SoloPlaybackLifecycleState

    data class Engaged(
        val owner: PlaybackSourceOwner,
        override val backgrounded: Boolean,
        val playIntent: Boolean
    ) : SoloPlaybackLifecycleState

    data class Parked(val playback: ParkedSoloPlayback, override val backgrounded: Boolean) :
        SoloPlaybackLifecycleState
}

/**
 * Owns solo playback position, reader ownership and valid lifecycle
 * transitions. A solo HLS reader is detached into parked state before
 * teardown and only rebuilt by an explicit playback attempt; direct and local
 * sources stay engaged across background pauses. Party playback owns its own
 * lifecycle and never uses this owner.
 */
internal interface SoloPlaybackLifecycle {
    val state: SoloPlaybackLifecycleState
    val backgrounded: Boolean
    val playIntent: Boolean
    val owner: PlaybackSourceOwner?
    val parked: ParkedSoloPlayback?

    fun beginAttempt(playWhenReady: Boolean)
    fun useSource(owner: PlaybackSourceOwner)
    fun setPlayIntent(value: Boolean)
    fun setBackgrounded(value: Boolean)
    fun detachHls(itemId: String, positionMs: Long, durationMs: Long): ParkedSoloPlayback?
    fun seekParked(positionMs: Long, durationMs: Long): ParkedSoloPlayback?
    fun positionMs(enginePositionMs: Long?, fallbackPositionMs: Long): Long
    fun durationMs(engineDurationMs: Long): Long
    fun clearSource()
    fun reset()
}

internal fun playbackSourceOwner(mode: PlaybackMode, local: Boolean): PlaybackSourceOwner = when {
    local -> PlaybackSourceOwner.Local
    mode == PlaybackMode.Direct -> PlaybackSourceOwner.Direct
    else -> PlaybackSourceOwner.SoloHls
}

internal class DefaultSoloPlaybackLifecycle : SoloPlaybackLifecycle {
    override var state: SoloPlaybackLifecycleState =
        SoloPlaybackLifecycleState.Disengaged(backgrounded = false, playIntent = false)
        private set

    override val backgrounded: Boolean
        get() = state.backgrounded

    override val playIntent: Boolean
        get() = when (val current = state) {
            is SoloPlaybackLifecycleState.Disengaged -> current.playIntent
            is SoloPlaybackLifecycleState.Engaged -> current.playIntent
            is SoloPlaybackLifecycleState.Parked -> false
        }

    override val owner: PlaybackSourceOwner?
        get() = (state as? SoloPlaybackLifecycleState.Engaged)?.owner

    override val parked: ParkedSoloPlayback?
        get() = (state as? SoloPlaybackLifecycleState.Parked)?.playback

    override fun beginAttempt(playWhenReady: Boolean) {
        val backgrounded = state.backgrounded
        state = SoloPlaybackLifecycleState.Disengaged(
            backgrounded = backgrounded,
            playIntent = playWhenReady && !backgrounded
        )
    }

    override fun useSource(owner: PlaybackSourceOwner) {
        val current = state
        val backgrounded = current.backgrounded
        val intent = when (current) {
            is SoloPlaybackLifecycleState.Parked -> false
            is SoloPlaybackLifecycleState.Disengaged -> current.playIntent
            is SoloPlaybackLifecycleState.Engaged -> current.playIntent
        }
        state = SoloPlaybackLifecycleState.Engaged(
            owner = owner,
            backgrounded = backgrounded,
            playIntent = intent && !backgrounded
        )
    }

    override fun setPlayIntent(value: Boolean) {
        val enabled = value && !state.backgrounded
        state = when (val current = state) {
            is SoloPlaybackLifecycleState.Disengaged -> current.copy(playIntent = enabled)
            is SoloPlaybackLifecycleState.Engaged -> current.copy(playIntent = enabled)
            is SoloPlaybackLifecycleState.Parked -> current
        }
    }

    override fun setBackgrounded(value: Boolean) {
        state = when (val current = state) {
            is SoloPlaybackLifecycleState.Disengaged -> current.copy(
                backgrounded = value,
                playIntent = current.playIntent && !value
            )
            is SoloPlaybackLifecycleState.Engaged -> current.copy(
                backgrounded = value,
                playIntent = current.playIntent && !value
            )
            is SoloPlaybackLifecycleState.Parked -> current.copy(backgrounded = value)
        }
    }

    override fun detachHls(
        itemId: String,
        positionMs: Long,
        durationMs: Long
    ): ParkedSoloPlayback? {
        val current = state as? SoloPlaybackLifecycleState.Engaged ?: return null
        if (current.owner != PlaybackSourceOwner.SoloHls) return null
        val playback = ParkedSoloPlayback(
            itemId = itemId,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L)
        )
        state = SoloPlaybackLifecycleState.Parked(
            playback = playback,
            backgrounded = current.backgrounded
        )
        return playback
    }

    override fun seekParked(positionMs: Long, durationMs: Long): ParkedSoloPlayback? {
        val current = state as? SoloPlaybackLifecycleState.Parked ?: return null
        val resolvedDuration = durationMs.takeIf { it > 0L } ?: current.playback.durationMs
        val resolvedPosition = if (resolvedDuration > 0L) {
            positionMs.coerceIn(0L, resolvedDuration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
        val playback = current.playback.copy(
            positionMs = resolvedPosition,
            durationMs = resolvedDuration
        )
        state = current.copy(playback = playback)
        return playback
    }

    override fun positionMs(enginePositionMs: Long?, fallbackPositionMs: Long): Long {
        parked?.let { return it.positionMs }
        if (enginePositionMs != null) return enginePositionMs.coerceAtLeast(0L)
        return fallbackPositionMs.coerceAtLeast(0L)
    }

    override fun durationMs(engineDurationMs: Long): Long {
        val parkedDuration = parked?.durationMs
        return if (parkedDuration != null && parkedDuration > 0L) {
            parkedDuration
        } else {
            engineDurationMs
        }
    }

    override fun clearSource() {
        val backgrounded = state.backgrounded
        state = SoloPlaybackLifecycleState.Disengaged(
            backgrounded = backgrounded,
            playIntent = false
        )
    }

    override fun reset() {
        state = SoloPlaybackLifecycleState.Disengaged(
            backgrounded = false,
            playIntent = false
        )
    }
}
