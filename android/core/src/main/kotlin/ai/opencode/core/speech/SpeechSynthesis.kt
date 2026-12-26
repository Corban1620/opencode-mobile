package ai.opencode.core.speech

import ai.opencode.core.R
import ai.opencode.core.dependencies.AppContext
import ai.opencode.core.dependencies.DependencyKey
import ai.opencode.core.dependencies.dependency
import ai.opencode.core.log.AppLog
import ai.opencode.core.strings.localized
import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.annotation.StringRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/** Settings › Text To Speech › Voice. Five presets, resolved against the device's TTS voices. */
@kotlinx.serialization.Serializable
enum class SpeechVoice(
    val voiceIndex: Int,
    val pitch: Float,
    @StringRes private val titleRes: Int,
) {
    Default(0, 1.0f, R.string.core_speech_voice_default),
    Clear(0, 1.0f, R.string.core_speech_voice_clear),
    Warm(1, 0.9f, R.string.core_speech_voice_warm),
    Bright(2, 1.15f, R.string.core_speech_voice_bright),
    Deep(3, 0.8f, R.string.core_speech_voice_deep),
    ;

    val title: String get() = localized(titleRes)

    /** [null] keeps the system voice for [Default]; other presets choose a distinct installed voice. */
    fun resolve(voices: Set<Voice>?): Voice? {
        if (this == Default || voices.isNullOrEmpty()) return null
        val english = voices.filter { it.locale.language.equals("en", ignoreCase = true) }
        val local = english.filter { !it.isNetworkConnectionRequired && it.name.contains("-local", ignoreCase = true) }
        val pool = (local.ifEmpty { english.filter { !it.isNetworkConnectionRequired } }.ifEmpty { english }.ifEmpty { voices.toList() })
            .sortedWith(compareBy({ it.locale.toLanguageTag() }, { it.name }))
        return pool[voiceIndex.coerceAtMost(pool.lastIndex)]
    }
}

/** Settings › Text To Speech › Speed. */
@kotlinx.serialization.Serializable
enum class SpeechSpeed(
    val rate: Float,
    @StringRes private val titleRes: Int,
) {
    Slow(0.75f, R.string.core_speech_speed_slow),
    Normal(1.0f, R.string.core_speech_speed_normal),
    Fast(1.25f, R.string.core_speech_speed_fast),
    Faster(1.5f, R.string.core_speech_speed_faster),
    Fastest(2.0f, R.string.core_speech_speed_fastest),
    ;

    val title: String get() = localized(titleRes)
}

/** Which reply (or the Settings preview) is being read aloud. */
data class SpeechPlayback(val isSpeaking: Boolean = false, val key: String? = null)

/** Android's system TextToSpeech, behind a dependency so views and reducers never hold an engine. */
interface SpeechSynthesisClient {
    val playback: StateFlow<SpeechPlayback>
    fun speak(text: String, key: String, voice: SpeechVoice, speed: SpeechSpeed)
    fun stop()

    companion object Key : DependencyKey<SpeechSynthesisClient> {
        override val liveValue: SpeechSynthesisClient by lazy { AndroidSpeechSynthesis(dependency(AppContext)) }
        override val testValue: SpeechSynthesisClient = object : SpeechSynthesisClient {
            override val playback = MutableStateFlow(SpeechPlayback())
            override fun speak(text: String, key: String, voice: SpeechVoice, speed: SpeechSpeed) = Unit
            override fun stop() = Unit
        }
    }
}

private class AndroidSpeechSynthesis(private val context: Context) : SpeechSynthesisClient {
    private class Request(val key: String, val chunks: List<String>, val voice: SpeechVoice, val speed: SpeechSpeed, val generation: Int) {
        val completed = HashSet<Int>()
    }

    private val _playback = MutableStateFlow(SpeechPlayback())
    override val playback: StateFlow<SpeechPlayback> = _playback.asStateFlow()
    private var engine: TextToSpeech? = null
    private var initFailed = false
    private var generation = 0
    private var request: Request? = null

    @Synchronized
    override fun speak(text: String, key: String, voice: SpeechVoice, speed: SpeechSpeed) {
        val chunks = SpeechText.chunks(SpeechText.forSpeech(text))
        if (chunks.isEmpty()) return
        engine?.stop()
        request = null
        val current = Request(key, chunks, voice, speed, ++generation)
        request = current
        _playback.value = SpeechPlayback(isSpeaking = true, key = key)
        val ready = engine
        if (ready != null) start(current, ready) else initialize(current)
    }

    @Synchronized
    override fun stop() {
        engine?.stop()
        request = null
        _playback.value = SpeechPlayback()
    }

    private fun initialize(current: Request) {
        if (initFailed) {
            request = null
            _playback.value = SpeechPlayback()
            return
        }
        try {
            engine = TextToSpeech(context.applicationContext) { status ->
                if (status != TextToSpeech.SUCCESS) {
                    AppLog.voice.error { "speech-init-failed status=$status" }
                    initFailed = true
                    synchronized(this) {
                        if (request?.generation == current.generation) {
                            request = null
                            _playback.value = SpeechPlayback()
                        }
                    }
                    return@TextToSpeech
                }
                val created = engine ?: return@TextToSpeech
                created.setOnUtteranceProgressListener(listener)
                synchronized(this) { request?.let { start(it, created) } }
            }
        } catch (error: Exception) {
            AppLog.voice.error { "speech-init-error ${error.javaClass.simpleName}" }
            initFailed = true
            request = null
            _playback.value = SpeechPlayback()
        }
    }

    @Synchronized
    private fun start(current: Request, tts: TextToSpeech) {
        tts.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        tts.setSpeechRate(current.speed.rate)
        tts.setPitch(current.voice.pitch)
        val chosen = current.voice.resolve(tts.voices)
        if (chosen != null) tts.voice = chosen else tts.language = Locale.getDefault()
        AppLog.voice.debug { "speech-start voice=${chosen?.name ?: "default"} rate=${current.speed.rate} pitch=${current.voice.pitch} chunks=${current.chunks.size}" }
        current.chunks.forEachIndexed { index, chunk ->
            val utteranceID = "${current.generation}-$index"
            val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (tts.speak(chunk, mode, null, utteranceID) != TextToSpeech.SUCCESS) {
                AppLog.voice.error { "speech-speak-failed chunk=$index/${current.chunks.size}" }
                finish(utteranceID)
            }
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = finish(utteranceId)
        override fun onError(utteranceId: String?) = finish(utteranceId)
        override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
    }

    @Synchronized
    private fun finish(utteranceID: String?) {
        val current = request ?: return
        val parts = utteranceID?.split('-') ?: return
        if (parts.getOrNull(0)?.toIntOrNull() != current.generation) return
        val index = parts.getOrNull(1)?.toIntOrNull() ?: return
        if (current.completed.add(index)) {
            AppLog.voice.debug { "speech-finish index=$index completed=${current.completed.size}/${current.chunks.size}" }
            if (current.completed.size >= current.chunks.size) {
                request = null
                _playback.value = SpeechPlayback()
            }
        }
    }
}
