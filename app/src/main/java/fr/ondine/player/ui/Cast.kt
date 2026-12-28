package fr.ondine.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ondine.player.data.Graph
import kotlin.math.roundToInt

@Composable
fun CastButton() {
    val available by Graph.cast.castContext.collectAsStateWithLifecycle()
    if (available == null) return
    val devices by Graph.cast.devices.collectAsStateWithLifecycle()
    val open = LocalCastSheet.current
    val connected = devices.firstOrNull { it.connected }
    IconButton(onClick = open) {
        if (connected != null) Icon(Icons.Rounded.CastConnected, "Écoute sur ${connected.name}", tint = Lagoon)
        else Icon(Icons.Rounded.Cast, "Écouter sur un Chromecast")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(onDismiss: () -> Unit) {
    val devices by Graph.cast.devices.collectAsStateWithLifecycle()
    val active = devices.firstOrNull { it.connected || it.connecting }
    DisposableEffect(Unit) {
        Graph.cast.startScan()
        onDispose { Graph.cast.stopScan() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Deep) {
        Text("Écouter sur", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        DeviceRow(Icons.Rounded.PhoneAndroid, "Ce téléphone", selected = active == null, busy = false) {
            if (active != null) Graph.cast.disconnect()
            onDismiss()
        }
        devices.forEach { device ->
            DeviceRow(Icons.Rounded.Speaker, device.name, selected = device.connected, busy = device.connecting) {
                if (device != active) Graph.cast.connect(device.id)
            }
            if (device.connected && device.volumeMax > 0) {
                var dragging by remember(device.id) { mutableStateOf<Float?>(null) }
                Column(Modifier.padding(start = 62.dp, end = 24.dp)) {
                    Text("Volume", color = Mist, style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = dragging ?: device.volume.toFloat(),
                        onValueChange = {
                            dragging = it
                            Graph.cast.setVolume(device.id, it.roundToInt())
                        },
                        onValueChangeFinished = { dragging = null },
                        valueRange = 0f..device.volumeMax.toFloat(),
                    )
                }
            }
        }
        if (devices.isEmpty()) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(18.dp))
                Text("Recherche… Le téléphone et le Chromecast doivent être sur le même Wi-Fi.", color = Mist)
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun DeviceRow(icon: ImageVector, name: String, selected: Boolean, busy: Boolean, onClick: () -> Unit) {
    val tint = if (selected) Lagoon else Foam
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(18.dp))
        Text(name, Modifier.weight(1f), color = tint)
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else if (selected) Text("En cours", color = Lagoon, style = MaterialTheme.typography.bodySmall)
    }
}
