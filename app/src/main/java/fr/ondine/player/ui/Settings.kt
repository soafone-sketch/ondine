package fr.ondine.player.ui

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ondine.player.core.EQ_FREQUENCIES
import fr.ondine.player.core.EQ_RANGE
import fr.ondine.player.core.frequencyAt
import fr.ondine.player.core.responseDb
import fr.ondine.player.data.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private fun dbLabel(v: Float): String {
    val n = if (v % 1f == 0f) "${v.toInt()}" else "$v".replace('.', ',')
    return if (v > 0) "+$n" else n
}

private fun hzLabel(f: Int) = if (f >= 1000) "${f / 1000}k" else "$f"

private enum class NameDialog { SAVE, RENAME }

@Composable
fun EqualizerScreen() {
    val eq by Graph.eq.collectAsStateWithLifecycle()
    val castDevices by Graph.cast.devices.collectAsStateWithLifecycle()
    val castDevice = castDevices.firstOrNull { it.connected }
    var dialog by remember { mutableStateOf<NameDialog?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selected = eq.presets.firstOrNull { it.id == eq.presetId }

    Column(Modifier.fillMaxSize().padding(LocalBars.current).verticalScroll(rememberScrollState())) {
        BackBar("Égaliseur") {
            Switch(
                checked = eq.enabled,
                onCheckedChange = { on -> Graph.updateEq { it.copy(enabled = on) } },
                modifier = Modifier.padding(end = 16.dp).semantics { contentDescription = "Activer l'égaliseur" },
            )
        }
        castDevice?.let {
            Text("La musique joue sur ${it.name}. L'égaliseur n'agit que sur le son du téléphone.",
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Lagoon)
        }
        PresetRow("Préréglages", fr.ondine.player.core.EQ_FACTORY, eq.presetId)
        if (eq.custom.isNotEmpty()) PresetRow("Les tiens", eq.custom, eq.presetId)

        EqGraph(eq.gains, eq.enabled) { band, gain -> Graph.updateEq { it.withBand(band, gain) } }

        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selected == null) Button(onClick = { dialog = NameDialog.SAVE }) { Text("Enregistrer ce réglage") }
            if (eq.isCustomSelected) {
                OutlinedButton(onClick = { dialog = NameDialog.RENAME }) { Text("Renommer") }
                OutlinedButton(onClick = { confirmDelete = true }) { Text("Supprimer") }
            }
        }
        Text(
            if (selected == null) "Réglage personnalisé, pas encore enregistré." else "Fais glisser une bande pour créer ton propre réglage.",
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = Mist, style = MaterialTheme.typography.bodySmall,
        )

        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Volume général", Modifier.weight(1f))
            Text("${dbLabel(eq.preamp)} dB", color = Mist)
        }
        Slider(
            value = eq.preamp, onValueChange = { v -> Graph.updateEq { it.copy(preamp = (v * 2).roundToInt() / 2f) } },
            valueRange = -EQ_RANGE..EQ_RANGE, enabled = eq.enabled, modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Éviter la saturation")
                Text("Baisse un peu le volume quand des bandes sont montées.", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = eq.autoHeadroom, onCheckedChange = { on -> Graph.updateEq { it.copy(autoHeadroom = on) } })
        }
        Spacer(Modifier.height(24.dp))
    }

    dialog?.let { mode ->
        var name by remember { mutableStateOf(if (mode == NameDialog.RENAME) selected?.name.orEmpty() else "") }
        val existing = eq.customNamed(name)
        val taken = eq.nameReserved(name) || (mode == NameDialog.RENAME && existing != null && existing.id != eq.presetId)
        AlertDialog(
            onDismissRequest = { dialog = null },
            containerColor = Deep,
            title = { Text(if (mode == NameDialog.SAVE) "Enregistrer le préréglage" else "Renommer le préréglage") },
            text = {
                OutlinedTextField(
                    name, { name = it.take(30) }, singleLine = true, isError = taken, label = { Text("Nom") },
                    supportingText = {
                        if (taken) Text("Ce nom est déjà pris.")
                        else if (mode == NameDialog.SAVE && existing != null) Text("Remplacera ton préréglage « ${existing.name} ».")
                    },
                )
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && !taken, onClick = {
                    val id = eq.presetId
                    Graph.updateEq { if (mode == NameDialog.RENAME && id != null) it.rename(id, name) else it.save(name) }
                    dialog = null
                }) { Text("Enregistrer") }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Annuler") } },
        )
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        containerColor = Deep,
        title = { Text("Supprimer « ${selected?.name.orEmpty()} » ?") },
        text = { Text("Le son ne change pas, mais ce préréglage disparaît de ta liste.") },
        confirmButton = {
            TextButton(onClick = {
                eq.presetId?.let { id -> Graph.updateEq { it.delete(id) } }
                confirmDelete = false
            }) { Text("Supprimer") }
        },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
    )
}

@Composable
private fun PresetRow(title: String, presets: List<fr.ondine.player.core.EqPreset>, selected: String?) {
    Text(title, Modifier.padding(start = 20.dp, top = 8.dp), color = Mist, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { p ->
            FilterChip(selected = p.id == selected, onClick = { Graph.updateEq { it.select(p) } }, label = { Text(p.name) })
        }
    }
}

/** Les 10 bandes, avec derrière elles la courbe réellement appliquée au son. */
@Composable
private fun EqGraph(gains: List<Float>, enabled: Boolean, onChange: (Int, Float) -> Unit) {
    val accent = if (enabled) Apricot else Mist
    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp).fillMaxWidth().background(Deep, RoundedCornerShape(18.dp)).padding(horizontal = 6.dp, vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth()) {
            gains.forEach { g -> CenteredLabel(dbLabel(g), if (g == 0f) Mist else accent, Modifier.weight(1f)) }
        }
        Box(Modifier.fillMaxWidth().height(230.dp).padding(vertical = 8.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                fun y(db: Float) = size.height * (0.5f - db / (2 * EQ_RANGE))
                for (db in listOf(-6f, 0f, 6f)) drawLine(Raised, Offset(0f, y(db)), Offset(size.width, y(db)), if (db == 0f) 3f else 1.5f)
                val curve = Path()
                for (i in 0..100) {
                    val x = i / 100f
                    val point = y(responseDb(gains, frequencyAt(x).coerceAtMost(20000.0)).coerceIn(-EQ_RANGE, EQ_RANGE))
                    if (i == 0) curve.moveTo(0f, point) else curve.lineTo(x * size.width, point)
                }
                drawPath(curve, Lagoon.copy(alpha = if (enabled) 0.9f else 0.3f), style = Stroke(width = 2.dp.toPx()))
            }
            Row(Modifier.fillMaxSize()) {
                gains.forEachIndexed { i, gain -> Band(i, gain, enabled, Modifier.weight(1f)) { onChange(i, it) } }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            EQ_FREQUENCIES.forEach { CenteredLabel(hzLabel(it), Mist, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun CenteredLabel(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier) =
    Text(text, modifier, color = color, fontSize = 11.sp, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)

@Composable
private fun Band(index: Int, gain: Float, enabled: Boolean, modifier: Modifier, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val accent = if (enabled) Apricot else Mist
    Canvas(
        modifier.fillMaxHeight()
            .semantics {
                contentDescription = "${EQ_FREQUENCIES[index]} hertz, ${dbLabel(gain)} décibels"
                progressBarRangeInfo = ProgressBarRangeInfo(gain, -EQ_RANGE..EQ_RANGE, 47)
                setProgress { change(it); true }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures { event, _ ->
                    event.consume()
                    change(EQ_RANGE * (1 - 2 * event.position.y / size.height))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onTap = { change(EQ_RANGE * (1 - 2 * it.y / size.height)) })
            }
    ) {
        val x = size.width / 2
        val y = size.height * (0.5f - gain / (2 * EQ_RANGE))
        drawLine(Raised, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(accent, Offset(x, size.height / 2), Offset(x, y), 4.dp.toPx(), androidx.compose.ui.graphics.StrokeCap.Round)
        val thumb = Size(20.dp.toPx(), 12.dp.toPx())
        drawRoundRect(accent, Offset(x - thumb.width / 2, y - thumb.height / 2), thumb, CornerRadius(6.dp.toPx()))
    }
}

private val qualities = listOf(0 to "Originale", 320 to "MP3 320", 192 to "MP3 192", 128 to "MP3 128")

@Composable
fun SettingsScreen() {
    val account by Graph.account.collectAsStateWithLifecycle()
    val downloads by Graph.downloaded.collectAsStateWithLifecycle()
    val nav = LocalNav.current
    val context = LocalContext.current
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val used by produceState(0L, downloads) { value = withContext(Dispatchers.IO) { Graph.downloads.totalBytes() } }

    Column(Modifier.fillMaxSize().padding(LocalBars.current).verticalScroll(rememberScrollState())) {
        BackBar("Réglages")
        SectionTitle("Son")
        OutlinedButton(onClick = { nav.navigate("equalizer") }, modifier = Modifier.padding(horizontal = 20.dp)) { Text("Ouvrir l'égaliseur") }
        Quality("Qualité en Wi-Fi", metered = false)
        Quality("Qualité en données mobiles", metered = true)
        Text("Le changement s'applique aux titres suivants.", Modifier.padding(horizontal = 20.dp), color = Mist, style = MaterialTheme.typography.bodySmall)

        SectionTitle("Hors ligne")
        Text("${count(downloads.size, "titre")} sur ce téléphone, ${Formatter.formatShortFileSize(context, used)}", Modifier.padding(horizontal = 20.dp), color = Mist)
        if (downloads.isNotEmpty()) TextButton(onClick = { confirmClear = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Tout supprimer") }

        SectionTitle("Serveur")
        Text("${account?.user.orEmpty()} sur ${account?.url.orEmpty()}", Modifier.padding(horizontal = 20.dp), color = Mist)
        TextButton(onClick = { confirmLogout = true }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Se déconnecter") }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmLogout) Confirm("Se déconnecter ?", "Les titres téléchargés seront effacés de ce téléphone.", "Se déconnecter", { confirmLogout = false }) { Graph.logout() }
    if (confirmClear) Confirm("Supprimer les téléchargements ?", "Ta musique reste sur le serveur.", "Supprimer", { confirmClear = false }) {
        Graph.removeDownloads(downloads.keys.toList())
    }
}

@Composable
internal fun Confirm(title: String, text: String, action: String, onDismiss: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = Deep,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(action) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
)

@Composable
private fun Quality(title: String, metered: Boolean) {
    var value by remember { mutableIntStateOf(Graph.quality(metered)) }
    Text(title, Modifier.padding(start = 20.dp, top = 16.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        qualities.forEach { (kbps, label) ->
            FilterChip(selected = value == kbps, onClick = { value = kbps; Graph.setQuality(metered, kbps) }, label = { Text(label) })
        }
    }
}
