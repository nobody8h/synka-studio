package com.synka.studio.media

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synka.studio.ColorBand
import com.synka.studio.PresetDomain
import com.synka.studio.SynkaBuiltInPresets
import com.synka.studio.SynkaEngine
import com.synka.studio.SynkaPreset
import java.util.Locale
import kotlin.math.roundToInt

private val PanelBg = Color(0xF2121214)
private val PanelCard = Color(0xFF1C1C1E)
private val PanelHairline = Color(0xFF2C2C2E)
private val Bronze = Color(0xFFD49A45)
private val TextMain = Color(0xFFEAEAEA)
private val TextMuted = Color(0xFF9E9EA6)

private fun bandColor(band: ColorBand): Color = when (band) {
    ColorBand.RED -> Color(0xFFE5484D)
    ColorBand.ORANGE -> Color(0xFFF08A2C)
    ColorBand.YELLOW -> Color(0xFFE8C93A)
    ColorBand.GREEN -> Color(0xFF3DBB5C)
    ColorBand.CYAN -> Color(0xFF2EBFC6)
    ColorBand.BLUE -> Color(0xFF3E7BE6)
    ColorBand.PURPLE -> Color(0xFF8E5BE0)
    ColorBand.MAGENTA -> Color(0xFFDB4FA6)
}

private enum class BandChannel(val label: String) { SAT("Punch"), HUE("Shade"), LUM("Bright") }

/** Shared panel frame: title row + scrollable body. */
@Composable
private fun PanelFrame(
    title: String,
    subtitle: String,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(PanelBg)
            .border(1.dp, PanelHairline, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = TextMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            PanelChip("Reset", onClick = onReset)
            Spacer(Modifier.width(6.dp))
            PanelChip("Done", onClick = onClose, filled = true)
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            content()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PanelChip(label: String, onClick: () -> Unit, filled: Boolean = false, selected: Boolean = false) {
    val active = filled || selected
    Text(
        text = label,
        color = if (active) Color(0xFF121212) else Bronze,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) Bronze else Color.Transparent)
            .border(1.dp, if (active) Bronze else PanelHairline, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(Locale.US),
        color = TextMuted,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun PresetStrip(presets: List<SynkaPreset>, activeId: String?, onApply: (SynkaPreset) -> Unit) {
    if (presets.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(presets, key = { it.id }) { preset ->
            PanelChip(
                label = preset.name,
                selected = preset.id == activeId,
                onClick = { onApply(preset) }
            )
        }
    }
}

/** One compact horizontal slider row; double-tap the label to zero it. */
@Composable
private fun CompactSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    resetValue: Float = 0f,
    dotColor: Color? = null
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .width(78.dp)
                .clickable { onChange(resetValue) }
        ) {
            if (dotColor != null) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(label, color = TextMain, fontSize = 11.5.sp, maxLines = 1)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = PanelHairline
            ),
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
        )
        Text(
            text = format(value),
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier
                .width(44.dp)
                .padding(start = 6.dp)
        )
    }
}

private fun signedInt(v: Float): String {
    val r = v.roundToInt()
    return if (r > 0) "+$r" else "$r"
}

private fun signedDb(v: Float): String = String.format(Locale.US, "%+.1f", v)

private fun freqLabel(hz: Float): String =
    if (hz >= 1000f) "${(hz / 1000f).let { if (it % 1f == 0f) it.toInt().toString() else String.format(Locale.US, "%.1f", it) }}k Hz"
    else "${hz.roundToInt()} Hz"

@Composable
private fun MasterBypassNotice(engine: SynkaEngine) {
    if (engine.isMasterEnabled) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(PanelCard)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            "Master bypass is on — changes won't be heard/seen.",
            color = TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.weight(1f)
        )
        PanelChip("Turn on", onClick = { engine.setMasterEnabled(true) }, filled = true)
    }
}

/** Classic Arka controls, live on the playing video. */
@Composable
fun VideoColorEqPanel(
    engine: SynkaEngine,
    gradeOn: Boolean,
    onGradeOnChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val arka = engine.activeArka
    var channel by remember { mutableStateOf(BandChannel.SAT) }
    val presets = remember(engine.userPresets, engine.favoriteIds) {
        engine.allPresets().filter { it.domain == PresetDomain.DISPLAY }
            .sortedByDescending { it.isFavorite }
    }

    PanelFrame(
        title = "Color EQ",
        subtitle = "Classic Arka • full per-colour grade on this video",
        onReset = { engine.resetToKora() },
        onClose = onClose,
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Grade this video", color = TextMain, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
            Switch(
                checked = gradeOn,
                onCheckedChange = onGradeOnChange,
                colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF121212), checkedTrackColor = Bronze)
            )
        }
        MasterBypassNotice(engine)

        SectionLabel("Presets")
        PresetStrip(presets, engine.activePresetId) { engine.applyPreset(it) }

        SectionLabel("Spectrum")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BandChannel.entries.forEach { ch ->
                PanelChip(ch.label, onClick = { channel = ch }, selected = channel == ch)
            }
        }
        ColorBand.entries.forEachIndexed { index, band ->
            val grade = arka.bands.getOrNull(index) ?: return@forEachIndexed
            val (value, range) = when (channel) {
                BandChannel.SAT -> grade.sat to -100f..100f
                BandChannel.HUE -> grade.hue to -30f..30f
                BandChannel.LUM -> grade.lum to -100f..100f
            }
            CompactSlider(
                label = band.label,
                value = value,
                range = range,
                accent = bandColor(band),
                dotColor = bandColor(band),
                format = ::signedInt,
                onChange = { v ->
                    val newBands = arka.bands.mapIndexed { i, b ->
                        if (i != index) b else when (channel) {
                            BandChannel.SAT -> b.copy(sat = v)
                            BandChannel.HUE -> b.copy(hue = v)
                            BandChannel.LUM -> b.copy(lum = v)
                        }
                    }
                    engine.updateArka(arka.copy(bands = newBands))
                }
            )
        }

        SectionLabel("Tone EQ")
        CompactSlider("Blacks", arka.blacks, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(blacks = it)) })
        CompactSlider("Shadows", arka.shadows, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(shadows = it)) })
        CompactSlider("Mids", arka.mids, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(mids = it)) })
        CompactSlider("Highlights", arka.highlights, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(highlights = it)) })
        CompactSlider("Whites", arka.whites, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(whites = it)) })

        SectionLabel("Mood")
        CompactSlider("Warmth", arka.warmth, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(warmth = it)) })
        CompactSlider("Tint", arka.tint, -100f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(tint = it)) })

        SectionLabel("Optics")
        CompactSlider("Paper", arka.paper, 0f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(paper = it)) })
        CompactSlider("Dimmer", arka.subzeroDimmer, 0f..100f, Bronze, ::signedInt, { engine.updateArka(arka.copy(subzeroDimmer = it)) })
    }
}

/** Svara controls; this player's audio runs through Svara, so changes are heard live. */
@Composable
fun VideoSoundEqPanel(
    engine: SynkaEngine,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val svara = engine.activeSvara
    val presets = remember(engine.userPresets, engine.favoriteIds) {
        engine.allPresets().filter { it.domain == PresetDomain.AUDIO }
            .sortedByDescending { it.isFavorite }
    }

    PanelFrame(
        title = "Sound EQ",
        subtitle = "Svara • live on this video's audio",
        onReset = { engine.applyPreset(SynkaBuiltInPresets.AUDIO_STUDIO_FLAT) },
        onClose = onClose,
        modifier = modifier
    ) {
        MasterBypassNotice(engine)

        SectionLabel("Presets")
        PresetStrip(presets, engine.activePresetId) { engine.applyPreset(it) }

        SectionLabel("Gain")
        CompactSlider("Pre-amp", svara.preAmpDb, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(preAmpDb = it)) })

        SectionLabel("10-band EQ")
        svara.bands.forEachIndexed { index, band ->
            CompactSlider(
                label = freqLabel(band.freqHz),
                value = band.gainDb,
                range = -18f..18f,
                accent = Bronze,
                format = ::signedDb,
                onChange = { v ->
                    val newBands = svara.bands.mapIndexed { i, b -> if (i == index) b.copy(gainDb = v) else b }
                    engine.updateSvara(svara.copy(bands = newBands))
                }
            )
        }

        SectionLabel("Sound contour")
        CompactSlider("Sub", svara.su, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(su = it)) })
        CompactSlider("Mid-bass", svara.mi, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(mi = it)) })
        CompactSlider("Vocals", svara.vo, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(vo = it)) })
        CompactSlider("Treble", svara.tr, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(tr = it)) })
        CompactSlider("Air", svara.ai, -12f..12f, Bronze, ::signedDb, { engine.updateSvara(svara.copy(ai = it)) })

        SectionLabel("Comfort")
        CompactSlider("Dialogue", svara.nightDialogue, 0f..100f, Bronze, ::signedInt, { engine.updateSvara(svara.copy(nightDialogue = it)) })
        CompactSlider("Balance L/R", svara.lrBalance, -100f..100f, Bronze, ::signedInt, { engine.updateSvara(svara.copy(lrBalance = it)) })
    }
}
