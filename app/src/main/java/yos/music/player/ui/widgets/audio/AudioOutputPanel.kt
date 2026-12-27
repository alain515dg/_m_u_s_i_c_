package yos.music.player.ui.widgets.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import yos.music.player.R
import yos.music.player.code.MediaController
import yos.music.player.data.libraries.artistsName
import yos.music.player.ui.theme.YosRoundedCornerShape

private data class Output(val type: Int, val name: String?, val active: Boolean)

private data class OutputState(
    val outputs: List<Output>,
    val volume: Int,
    val maxVolume: Int,
    val volumeFixed: Boolean,
)

private val shownTypes = setOf(
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_HEARING_AID,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER,
)

// Only what Android reports: before API 33 the routed output is unknown unless there is just one.
private fun readState(audio: AudioManager): OutputState {
    val devices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .filter { it.type in shownTypes }
        .distinctBy { it.type to it.productName?.toString() }
    val routed: Set<Int> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        audio.getAudioDevicesForAttributes(attributes).map { it.type }.toSet()
    } else if (devices.size == 1) {
        setOf(devices.first().type)
    } else {
        emptySet()
    }
    return OutputState(
        outputs = devices.map { Output(it.type, it.productName?.toString(), it.type in routed) },
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
        volumeFixed = audio.isVolumeFixed,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioOutputPanel(onDismiss: () -> Unit, onChangeOutput: () -> Unit) {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val state = remember { mutableStateOf(readState(audio)) }

    // Polls only while the panel is open: route and volume can change outside the app.
    LaunchedEffect(audio) {
        while (true) {
            state.value = readState(audio)
            delay(700)
        }
    }

    val colors = MaterialTheme.colorScheme
    val secondary = colors.onSurface.copy(alpha = 0.6f)
    val song = MediaController.musicPlaying.value

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = YosRoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = colors.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = song?.thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(YosRoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        song?.title.orEmpty(),
                        fontSize = 16.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        song?.artistsName.orEmpty(),
                        fontSize = 15.sp,
                        color = secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Text(stringResource(R.string.output_panel_devices), fontSize = 13.sp, color = secondary)
            state.value.outputs.forEach { output ->
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val name = if (output.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        stringResource(R.string.output_panel_this_phone)
                    } else {
                        output.name.orEmpty()
                    }
                    Text(
                        name,
                        fontSize = 16.sp,
                        color = if (output.active) colors.primary else colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    if (output.active) {
                        Text(stringResource(R.string.output_panel_active), fontSize = 13.sp, color = colors.primary)
                    }
                }
            }
            if (state.value.outputs.none { it.active }) {
                Text(stringResource(R.string.output_panel_unknown_active), fontSize = 13.sp, color = secondary)
            }

            Text(stringResource(R.string.output_panel_volume), fontSize = 13.sp, color = secondary)
            if (state.value.volumeFixed) {
                Text(stringResource(R.string.output_panel_volume_fixed), fontSize = 15.sp)
            } else {
                Slider(
                    value = state.value.volume.toFloat(),
                    valueRange = 0f..state.value.maxVolume.coerceAtLeast(1).toFloat(),
                    onValueChange = { value ->
                        // May be refused, for example by Do Not Disturb.
                        runCatching {
                            audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.toInt(), 0)
                        }
                        state.value = readState(audio)
                    },
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.output_panel_close), fontSize = 16.sp)
                }
                TextButton(onClick = onChangeOutput, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.output_panel_change), fontSize = 16.sp)
                }
            }
        }
    }
}
