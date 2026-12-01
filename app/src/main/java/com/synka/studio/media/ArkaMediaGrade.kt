package com.synka.studio.media

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val BarSurface = Color(0xFF1C1C1E)
private val BarHairline = Color(0xFF2C2C2E)
private val BarBronze = Color(0xFFD49A45)
private val BarText = Color(0xFFEAEAEA)
private val BarMuted = Color(0xFF9E9EA6)

/** Controls for the full Classic Arka grade on local videos and photos. */
@Composable
fun ArkaGradeBar(
    gradeOn: Boolean,
    masterBypassed: Boolean,
    onGradeOnChange: (Boolean) -> Unit,
    onCompareChange: (Boolean) -> Unit,
    onEditGrade: () -> Unit,
    onOpenPhoto: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(BarSurface)
            .border(
                1.dp,
                if (gradeOn && !masterBypassed) BarBronze.copy(alpha = 0.55f) else BarHairline,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Classic Arka grade", color = BarText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = when {
                        masterBypassed -> "Master bypass is on (turn master on to grade)"
                        gradeOn -> "Full per-colour grade on videos & photos"
                        else -> "Off • showing original"
                    },
                    color = BarMuted,
                    fontSize = 10.5.sp
                )
            }
            Switch(
                checked = gradeOn,
                onCheckedChange = onGradeOnChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF121212),
                    checkedTrackColor = BarBronze
                )
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            BarChip(
                label = "Hold: original",
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                onCompareChange(true)
                                try {
                                    tryAwaitRelease()
                                } finally {
                                    onCompareChange(false)
                                }
                            }
                        )
                    }
            )
            BarChip(
                label = "Edit grade",
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onEditGrade)
            )
            BarChip(
                label = "Open photo",
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpenPhoto)
            )
        }
    }
}

@Composable
private fun BarChip(label: String, modifier: Modifier = Modifier) {
    Text(
        text = label,
        color = BarBronze,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, BarHairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

/** Decodes a picked photo, downscaled so huge camera files don't exhaust memory. */
suspend fun decodePreviewBitmap(context: Context, uri: Uri, maxSide: Int = 2048): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val longest = maxOf(w, h)
                if (longest > maxSide) {
                    val scale = maxSide.toFloat() / longest
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1)
                    )
                }
            }.asImageBitmap()
        }.getOrNull()
    }
