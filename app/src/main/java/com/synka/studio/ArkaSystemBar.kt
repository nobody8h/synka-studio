package com.synka.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.synka.studio.system.SystemColorUnlockCard

/** Mirrors SynkaOverlayService.isMonochromeGrade so the UI knows when B&W is requested. */
private fun ArkaParams.wantsSystemMonochrome(): Boolean {
    if (bands.any { it.solo }) return false
    return bands.all { it.mute || it.sat <= -92f }
}

/**
 * Classic Arka previously had no way to reach the real screen except a hidden row in Settings.
 * This bar exposes the whole-screen filter and the one-time B&W unlock right where the grade is made.
 */
@Composable
fun ArkaSystemBar(
    engine: SynkaEngine,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = LocalSynkaColors.current
    var showUnlock by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        SynkaOverlayService.refreshPermissionState(context)
    }

    val running = SynkaOverlayService.isRunning && !SynkaOverlayService.isPausedByUser
    val hasOverlay = SynkaOverlayService.hasOverlayPermission
    val hasSecure = SynkaOverlayService.hasSecureSettingsGrant
    val wantsMono = engine.activeArka.wantsSystemMonochrome()

    val subtitle = when {
        !hasOverlay -> "Off • needs 'Display over other apps' (tap switch)"
        !running -> "Off • grade stays inside Synka"
        wantsMono && !hasSecure -> "On • B&W locked: tap Unlock B&W"
        wantsMono -> "On • true B&W when you leave Synka"
        else -> "On • warmth, paper & dimmer when you leave Synka"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(
                1.dp,
                if (running) colors.activeAccent.copy(alpha = 0.55f) else colors.hairline,
                RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Whole screen",
                color = colors.primaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = colors.secondaryText,
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!hasSecure) {
            Text(
                text = "Unlock B&W",
                color = colors.activeAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showUnlock = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Spacer(Modifier.width(4.dp))
        }

        Switch(
            checked = running,
            onCheckedChange = { wantOn ->
                if (wantOn) {
                    if (!SynkaOverlayService.hasOverlayPermission) {
                        OverlayPermissionHelper.openOverlayPermissionSettings(context)
                    } else {
                        SynkaOverlayService.updateFromEngine(
                            context,
                            engine.activeArka,
                            engine.isMasterEnabled
                        )
                        SynkaOverlayService.start(context)
                    }
                } else {
                    SynkaOverlayService.stop(context)
                }
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.background,
                checkedTrackColor = colors.activeAccent
            )
        )
    }

    if (showUnlock) {
        Dialog(onDismissRequest = { showUnlock = false }) {
            SystemColorUnlockCard(
                onUnlocked = {
                    SynkaOverlayService.refreshPermissionState(context)
                    showUnlock = false
                }
            )
        }
    }
}
