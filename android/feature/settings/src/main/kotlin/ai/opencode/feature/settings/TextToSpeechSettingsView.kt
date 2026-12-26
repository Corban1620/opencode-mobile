package ai.opencode.feature.settings

import ai.opencode.core.dependencies.dependency
import ai.opencode.core.sharing.SharedKeys
import ai.opencode.core.sharing.shared
import ai.opencode.core.speech.SpeechSpeed
import ai.opencode.core.speech.SpeechSynthesisClient
import ai.opencode.core.speech.SpeechVoice
import ai.opencode.core.ui.SFSymbol
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource

/** Settings › Text To Speech: the voice and speed used when a reply's speaker button is tapped. */
@Composable
fun TextToSpeechSettingsView(store: SettingsStore) {
    val voice by remember { shared(SharedKeys.speechVoice).flow }.collectAsState()
    val speed by remember { shared(SharedKeys.speechSpeed).flow }.collectAsState()
    val speech = remember { dependency(SpeechSynthesisClient) }
    val playback by speech.playback.collectAsState()
    val previewing = playback.isSpeaking && playback.key == "settings-preview"
    val send = { action: HomeSettingsFeature.Action -> store.send(SettingsFeature.Action.Settings(action)) }
    val footer = stringResource(R.string.settings_text_to_speech_footer)

    SettingsPageScaffold(title = stringResource(R.string.settings_text_to_speech_title), store = store) {
        settingsSection(key = "text-to-speech", footer = footerText(footer)) {
            SettingsMenuRow(
                title = stringResource(R.string.settings_text_to_speech_voice),
                value = voice.title,
                selection = voice,
                options = SpeechVoice.entries.map { SettingsMenuOption(it, it.title) },
                onSelect = { send(HomeSettingsFeature.Action.SpeechVoiceChanged(it)) },
            )
            SettingsDivider()
            SettingsMenuRow(
                title = stringResource(R.string.settings_text_to_speech_speed),
                value = speed.title,
                selection = speed,
                options = SpeechSpeed.entries.map { SettingsMenuOption(it, it.title) },
                onSelect = { send(HomeSettingsFeature.Action.SpeechSpeedChanged(it)) },
            )
            SettingsDivider()
            SettingsButtonRow(
                title = stringResource(if (previewing) R.string.settings_text_to_speech_stop else R.string.settings_text_to_speech_preview),
                symbol = if (previewing) SFSymbol.StopFill else SFSymbol.SpeakerWave2Fill,
                onClick = { send(if (previewing) HomeSettingsFeature.Action.SpeechStopTapped else HomeSettingsFeature.Action.SpeechPreviewTapped) },
            )
        }
    }
}
