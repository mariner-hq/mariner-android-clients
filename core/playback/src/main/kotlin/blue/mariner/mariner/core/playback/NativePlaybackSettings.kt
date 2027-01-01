package blue.mariner.mariner.core.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface NativeSettingsProvider {
    val nativeSettings: NativePlaybackSettings? get() = null
    val nativeOptions: StateFlow<List<NativeOption>>? get() = nativeSettings?.options
}

enum class NativeSetting { Audio, Captions, Speed, Quality }

/** Options are valid only in the snapshot that produced them. */
class NativeOption(
    val setting: NativeSetting,
    val selected: Boolean,
    val ordinal: Int = 0,
    val language: String? = null,
    val label: String? = null,
    val channels: Int = 0,
    val speed: Float = 1f,
    val height: Int = 0
) {
    fun title(
        locale: Locale,
        trackNumber: String,
        channelCount: String,
        off: String,
        automatic: String
    ): String {
        val number = NumberFormat.getNumberInstance(locale).apply { isGroupingUsed = false }
        return when (setting) {
            NativeSetting.Speed -> "${number.format(speed)}×"
            NativeSetting.Quality -> if (height == 0) automatic else "${number.format(height)}p"
            NativeSetting.Audio, NativeSetting.Captions -> {
                if (ordinal == 0) return off
                val name = language?.takeUnless { it == "und" }
                    ?.let { Locale.forLanguageTag(it).getDisplayName(locale) }
                listOfNotNull(trackNumber, name, label, channelCount.takeIf { channels > 0 })
                    .filter(String::isNotBlank).distinct().joinToString(" · ")
            }
        }
    }
}

/** Main-thread, player-scoped overrides. Never reuse an index after a track or player change. */
class NativePlaybackSettings internal constructor() {
    private val mutableOptions = MutableStateFlow<List<NativeOption>>(emptyList())
    val options: StateFlow<List<NativeOption>> = mutableOptions.asStateFlow()
    private var player: Player? = null
    private var tracks = Tracks.EMPTY
    private var targets = emptyMap<NativeOption, TrackSelectionOverride?>()
    private var speed = 1f
    private var maxHeight = Int.MAX_VALUE

    fun resetForItem() {
        speed = 1f
        maxHeight = Int.MAX_VALUE
    }

    internal fun attach(source: Player?) {
        player = source
        tracks = Tracks.EMPTY
        targets = emptyMap()
        mutableOptions.value = emptyList()
        if (source == null) return
        if (speed != 1f) source.setPlaybackSpeed(speed)
        if (maxHeight != Int.MAX_VALUE) {
            source.trackSelectionParameters =
                source.trackSelectionParameters.withHeight(maxHeight)
        }
        refresh(source)
    }

    internal fun refresh(source: Player) {
        if (source !== player) return
        val current = source.currentTracks
        val available = nativeTracks(current)
        val choices = buildList {
            addAll(available.keys)
            if (source.isCommandAvailable(Player.COMMAND_SET_SPEED_AND_PITCH)) {
                for (rate in listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)) {
                    add(
                        NativeOption(
                            NativeSetting.Speed,
                            source.playbackParameters.speed == rate,
                            speed = rate
                        )
                    )
                }
            }
            val heights = current.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                .flatMap { group ->
                    (0 until group.length).filter(group::isTrackSupported)
                        .map { group.getTrackFormat(it).height }
                }.filter { it > 0 }.distinct().sorted()
            if (heights.size > 1 || maxHeight != Int.MAX_VALUE) {
                add(NativeOption(NativeSetting.Quality, maxHeight == Int.MAX_VALUE))
                for (height in heights.dropLast(1)) {
                    add(NativeOption(NativeSetting.Quality, maxHeight == height, height = height))
                }
            }
        }
        tracks = current
        targets = available
        mutableOptions.value = choices
    }

    fun select(option: NativeOption) {
        val source = player ?: return
        if (options.value.none { it === option } || source.currentTracks != tracks) return
        val parameters = source.trackSelectionParameters
        when (option.setting) {
            NativeSetting.Speed -> {
                speed = option.speed
                source.setPlaybackSpeed(speed)
            }
            NativeSetting.Quality -> {
                maxHeight = option.height.takeIf { it > 0 } ?: Int.MAX_VALUE
                source.trackSelectionParameters = parameters.withHeight(maxHeight)
            }
            NativeSetting.Audio, NativeSetting.Captions -> {
                val override = targets[option]
                source.trackSelectionParameters = parameters.buildUpon().apply {
                    if (override == null) {
                        clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    } else {
                        setTrackTypeDisabled(override.type, false)
                        setOverrideForType(override)
                    }
                }.build()
            }
        }
        refresh(source)
    }

    private fun TrackSelectionParameters.withHeight(height: Int) =
        buildUpon().setMaxVideoSize(Int.MAX_VALUE, height).build()
}

internal fun nativeTracks(tracks: Tracks): Map<NativeOption, TrackSelectionOverride?> = buildMap {
    for (setting in listOf(NativeSetting.Audio, NativeSetting.Captions)) {
        val audio = setting == NativeSetting.Audio
        val type = if (audio) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT
        val tracksForType = mutableMapOf<NativeOption, TrackSelectionOverride>()
        for (group in tracks.groups) {
            if (group.type != type) continue
            for (index in 0 until group.length) {
                if (!group.isTrackSupported(index)) continue
                val format = group.getTrackFormat(index)
                val option = NativeOption(
                    setting,
                    group.isTrackSelected(index),
                    tracksForType.size + 1,
                    format.language,
                    format.label,
                    format.channelCount
                )
                tracksForType[option] = TrackSelectionOverride(group.mediaTrackGroup, index)
            }
        }
        if (tracksForType.isEmpty() || (audio && tracksForType.size == 1)) continue
        if (!audio) put(NativeOption(setting, !tracks.isTypeSelected(type)), null)
        putAll(tracksForType)
    }
}
