package one.only.player.feature.player.service.decoder

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.mediacodec.MediaCodecInfo
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * TV 上必须由 FFmpeg 解码、不能交给平台解码器的重型环绕音 mime（与 just-plus-player 一致）。
 *
 * 排除 AC4 / DTS:X-UHD：当前 ffmpeg 构建没有对应解码器，挡了会静音。
 */
internal val HEAVY_TV_AUDIO_MIMES = setOf(
    MimeTypes.AUDIO_AC3,
    MimeTypes.AUDIO_E_AC3,
    MimeTypes.AUDIO_E_AC3_JOC,
    MimeTypes.AUDIO_DTS,
    MimeTypes.AUDIO_DTS_HD,
    MimeTypes.AUDIO_DTS_EXPRESS,
    MimeTypes.AUDIO_TRUEHD,
)

/** 严格按 UI_MODE_TYPE_TELEVISION 判定；不用 isDeviceTvBox（它把 Fire TV / 缺 DocumentsUI 也算盒子）。 */
internal fun isTelevision(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
}

/**
 * TV 上把重型环绕音频从**平台解码器**摘走，让非 1x 落到 FfmpegAudioRenderer。
 *
 * 1x 不受影响：MediaCodecAudioRenderer.supportsFormat 先问 audioSink.supportsFormat，
 * 闸门放行 → bypass 直通，根本不查解码器列表。非 1x 闸门拒绝直通 → 平台解码器列表为空
 * → ffmpeg 解成 PCM → Downmix → Sonic（保调）→ 2ch PCM。
 *
 * 所有容器一视同仁很关键：以前只在 MKV 上挡，MP4 的 E-AC3 落到 OMX.MS.AC3.Decoder，
 * media3 给它下发 operating-rate = 48000 × speed（1.1x 超出该解码器的 8–48kHz 上限）
 * → 解出的 PCM 变调「大舌头」。
 */
@OptIn(UnstableApi::class)
internal class TvAwareMediaCodecSelector(private val isTv: Boolean) : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        if (isTv && mimeType in HEAVY_TV_AUDIO_MIMES) return emptyList()
        return DolbyPreferringMediaCodecSelector.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder,
        )
    }
}

@OptIn(UnstableApi::class)
internal object DolbyPreferringMediaCodecSelector : MediaCodecSelector {
    override fun getDecoderInfos(
        mimeType: String,
        requiresSecureDecoder: Boolean,
        requiresTunnelingDecoder: Boolean,
    ): List<MediaCodecInfo> {
        val decoderInfos = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder,
        )
        if (!mimeType.isDolbyAudioMimeType() || decoderInfos.size <= 1) return decoderInfos

        return decoderInfos.sortedWith(
            compareBy<MediaCodecInfo> { info ->
                when {
                    info.name.contains(DOLBY_DECODER_NAME_HINT, ignoreCase = true) -> 0
                    info.hardwareAccelerated -> 1
                    else -> 2
                }
            }.thenBy { it.name },
        )
    }
}

@OptIn(UnstableApi::class)
private fun String.isDolbyAudioMimeType(): Boolean = this == MimeTypes.AUDIO_AC3 ||
    this == MimeTypes.AUDIO_E_AC3 ||
    this == MimeTypes.AUDIO_E_AC3_JOC ||
    this == MimeTypes.AUDIO_AC4 ||
    this == MimeTypes.AUDIO_TRUEHD

private const val DOLBY_DECODER_NAME_HINT = "dolby"
