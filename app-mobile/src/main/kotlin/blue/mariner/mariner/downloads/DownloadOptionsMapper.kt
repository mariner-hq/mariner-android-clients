package blue.mariner.mariner.downloads

import android.content.Context
import android.text.format.Formatter
import blue.mariner.mariner.R
import blue.mariner.mariner.core.api.DownloadOptionsResponse
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Maps verified download options into localized choices with sensible defaults. */
class DownloadOptionsMapper @Inject constructor(@ApplicationContext private val context: Context) {
    fun map(options: DownloadOptionsResponse): DownloadOptionsContent {
        val tiers = options.tiers
            .filter { it.name.isNotBlank() }
            .map { tier ->
                DownloadTierOptionUi(
                    name = tier.name,
                    details = context.getString(
                        R.string.downloads_optionsTierDetails,
                        tier.width,
                        tier.height,
                        tier.videoBitrateKbps
                    )
                )
            }
        val codecs = options.codecs
            .filter { it.videoCodec.isNotBlank() }
            .distinctBy { it.videoCodec.trim().lowercase() }
            .map { codec ->
                val encoding = if (codec.hardware) {
                    context.getString(R.string.downloads_optionsHardware)
                } else {
                    context.getString(R.string.downloads_optionsSoftware)
                }
                DownloadCodecOptionUi(
                    videoCodec = codec.videoCodec,
                    label = codec.label.trim().ifEmpty { codec.videoCodec },
                    details = listOf(
                        context.getString(R.string.downloads_optionsCodecDetails, codec.container),
                        encoding
                    ).joinToString(context.getString(R.string.common_listSeparator))
                )
            }
        return DownloadOptionsContent(
            tiers = tiers,
            codecs = codecs,
            originalDetails = options.original?.let { original ->
                listOfNotNull(
                    original.container?.takeIf { it.isNotBlank() } ?: original.contentType,
                    original.videoCodec,
                    original.audioCodec,
                    Formatter.formatFileSize(context, original.sizeBytes)
                ).filter { it.isNotBlank() }
                    .joinToString(context.getString(R.string.downloads_detailsSeparator))
            },
            mode = if (options.original != null && tiers.isEmpty() && codecs.isEmpty()) {
                DownloadMode.Original
            } else {
                DownloadMode.Prepared
            },
            selectedTierName = defaultTier(tiers),
            selectedCodecVideo = defaultCodec(codecs)
        )
    }

    private fun defaultTier(tiers: List<DownloadTierOptionUi>): String? {
        val preferred = tiers.firstOrNull { it.name.trim().equals(DEFAULT_TIER, ignoreCase = true) }
        return preferred?.name ?: tiers.firstOrNull()?.name
    }

    private fun defaultCodec(codecs: List<DownloadCodecOptionUi>): String? {
        val preferred = codecs.firstOrNull { codec ->
            val normalized = codec.videoCodec.trim().lowercase()
            val label = codec.label.trim().lowercase()
            normalized in DEFAULT_CODEC_ALIASES || label.contains(DEFAULT_CODEC_LABEL)
        }
        return preferred?.videoCodec ?: codecs.firstOrNull()?.videoCodec
    }

    private companion object {
        const val DEFAULT_TIER = "720p"
        const val DEFAULT_CODEC_LABEL = "264"
        val DEFAULT_CODEC_ALIASES = setOf("h264", "avc", "avc1", "x264")
    }
}
