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

internal fun playbackSourceOwner(mode: PlaybackMode, local: Boolean): PlaybackSourceOwner = when {
    local -> PlaybackSourceOwner.Local
    mode == PlaybackMode.Direct -> PlaybackSourceOwner.Direct
    else -> PlaybackSourceOwner.SoloHls
}

/**
 * Owns solo playback position, reader ownership and valid lifecycle
 * transitions. A solo HLS reader is detached into parked state before
 * teardown and only rebuilt by an explicit playback attempt; direct and local
 * sources stay engaged across background pauses. Party playback owns its own
 * lifecycle and never uses this owner.
 */
internal class SoloPlaybackLifecycle {
    private sealed interface State {
        val backgrounded: Boolean

        data class Disengaged(override val backgrounded: Boolean, val playIntent: Boolean) : State

        data class Engaged(
            val owner: PlaybackSourceOwner,
            override val backgrounded: Boolean,
            val playIntent: Boolean
        ) : State

        data class Parked(val playback: ParkedSoloPlayback, override val backgrounded: Boolean) :
            State
    }

    private var state: State = State.Disengaged(backgrounded = false, playIntent = false)

    val backgrounded: Boolean
        get() = state.backgrounded

    val playIntent: Boolean
        get() = when (val current = state) {
            is State.Disengaged -> current.playIntent
            is State.Engaged -> current.playIntent
            is State.Parked -> false
        }

    val owner: PlaybackSourceOwner?
        get() = (state as? State.Engaged)?.owner

    val parked: ParkedSoloPlayback?
        get() = (state as? State.Parked)?.playback

    fun beginAttempt(playWhenReady: Boolean) {
        val backgrounded = state.backgrounded
        state = State.Disengaged(
            backgrounded = backgrounded,
            playIntent = playWhenReady && !backgrounded
        )
    }

    fun useSource(owner: PlaybackSourceOwner) {
        val current = state
        val backgrounded = current.backgrounded
        val intent = when (current) {
            is State.Parked -> false
            is State.Disengaged -> current.playIntent
            is State.Engaged -> current.playIntent
        }
        state = State.Engaged(
            owner = owner,
            backgrounded = backgrounded,
            playIntent = intent && !backgrounded
        )
    }

    fun setPlayIntent(value: Boolean) {
        val enabled = value && !state.backgrounded
        state = when (val current = state) {
            is State.Disengaged -> current.copy(playIntent = enabled)
            is State.Engaged -> current.copy(playIntent = enabled)
            is State.Parked -> current
        }
    }

    fun setBackgrounded(value: Boolean) {
        state = when (val current = state) {
            is State.Disengaged -> current.copy(
                backgrounded = value,
                playIntent = current.playIntent && !value
            )
            is State.Engaged -> current.copy(
                backgrounded = value,
                playIntent = current.playIntent && !value
            )
            is State.Parked -> current.copy(backgrounded = value)
        }
    }

    fun detachHls(itemId: String, positionMs: Long, durationMs: Long): ParkedSoloPlayback? {
        val current = state as? State.Engaged ?: return null
        if (current.owner != PlaybackSourceOwner.SoloHls) return null
        val playback = ParkedSoloPlayback(
            itemId = itemId,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L)
        )
        state = State.Parked(
            playback = playback,
            backgrounded = current.backgrounded
        )
        return playback
    }

    fun seekParked(positionMs: Long, durationMs: Long): ParkedSoloPlayback? {
        val current = state as? State.Parked ?: return null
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

    fun positionMs(enginePositionMs: Long?, fallbackPositionMs: Long): Long {
        parked?.let { return it.positionMs }
        if (enginePositionMs != null) return enginePositionMs.coerceAtLeast(0L)
        return fallbackPositionMs.coerceAtLeast(0L)
    }

    fun durationMs(engineDurationMs: Long): Long {
        val parkedDuration = parked?.durationMs
        return if (parkedDuration != null && parkedDuration > 0L) {
            parkedDuration
        } else {
            engineDurationMs
        }
    }

    fun clearSource() {
        val backgrounded = state.backgrounded
        state = State.Disengaged(
            backgrounded = backgrounded,
            playIntent = false
        )
    }

    fun reset() {
        state = State.Disengaged(backgrounded = false, playIntent = false)
    }
}
