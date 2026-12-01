package com.synka.studio.system

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.synka.studio.LocalSynkaColors
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

private tailrec fun Context.findOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findOwner()
    else -> null
}

/**
 * Guides the user through the lowest-friction path to real system colour control:
 * install/start Shizuku once -> allow Synka -> Synka grants itself WRITE_SECURE_SETTINGS.
 */
@Composable
fun SystemColorUnlockCard(
    modifier: Modifier = Modifier,
    onUnlocked: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = LocalSynkaColors.current
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var status by remember { mutableStateOf(ShizukuSetup.status(context)) }
    var unlocked by remember { mutableStateOf(ShizukuSetup.hasSecureSettings(context)) }
    var busy by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        status = ShizukuSetup.status(context)
        unlocked = ShizukuSetup.hasSecureSettings(context)
    }

    fun runGrant() {
        if (busy) return
        busy = true
        lastError = null
        scope.launch {
            val result = ShizukuSetup.grantSecureSettings(context)
            busy = false
            refresh()
            result.onSuccess {
                Toast.makeText(context, "Unlocked: true system B&W is ready.", Toast.LENGTH_SHORT).show()
                onUnlocked()
            }.onFailure {
                lastError = it.message ?: "Unknown error"
            }
        }
    }

    DisposableEffect(Unit) {
        val owner = context.findOwner()
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        owner?.lifecycle?.addObserver(lifecycleObserver)

        val permListener = Shizuku.OnRequestPermissionResultListener { requestCode, result ->
            if (requestCode == ShizukuSetup.PERMISSION_REQUEST_CODE) {
                mainHandler.post {
                    refresh()
                    if (result == PackageManager.PERMISSION_GRANTED) runGrant()
                }
            }
        }
        val binderReceived = Shizuku.OnBinderReceivedListener { mainHandler.post { refresh() } }
        val binderDead = Shizuku.OnBinderDeadListener { mainHandler.post { refresh() } }
        runCatching {
            Shizuku.addRequestPermissionResultListener(permListener)
            Shizuku.addBinderReceivedListenerSticky(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
        }

        onDispose {
            owner?.lifecycle?.removeObserver(lifecycleObserver)
            runCatching {
                Shizuku.removeRequestPermissionResultListener(permListener)
                Shizuku.removeBinderReceivedListener(binderReceived)
                Shizuku.removeBinderDeadListener(binderDead)
            }
        }
    }

    val (headline, detail, actionLabel) = when {
        unlocked -> Triple(
            "System colour unlocked ✓",
            "True B&W works system-wide, even after reboot. Shizuku is no longer needed for it.",
            null
        )
        busy -> Triple("Unlocking…", "Granting permission through Shizuku.", null)
        status == ShizukuSetup.Status.READY -> Triple(
            "Shizuku ready",
            "One tap gives Synka permanent permission for true system B&W.",
            "Unlock now"
        )
        status == ShizukuSetup.Status.NEEDS_PERMISSION -> Triple(
            "Shizuku is running",
            "Allow Synka in the Shizuku popup. Unlock finishes automatically.",
            "Allow Synka"
        )
        status == ShizukuSetup.Status.NOT_RUNNING -> Triple(
            "Start Shizuku (one time)",
            "Open Shizuku → Start via Wireless debugging. Then come back here.",
            "Open Shizuku"
        )
        status == ShizukuSetup.Status.OUTDATED -> Triple(
            "Shizuku is too old",
            "Update Shizuku to v11 or newer, start it, then come back.",
            "Update Shizuku"
        )
        else -> Triple(
            "Unlock true system B&W",
            "Needs a free app called Shizuku, one time only (no root, no PC).",
            "Get Shizuku"
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.elevatedSurface)
            .border(
                1.dp,
                if (unlocked) colors.activeAccent.copy(alpha = 0.55f) else colors.hairline,
                RoundedCornerShape(12.dp)
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(headline, color = colors.primaryText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(detail, color = colors.secondaryText, fontSize = 11.sp)

        lastError?.let {
            Text("Failed: $it", color = colors.masterActiveSwitch, fontSize = 11.sp)
        }

        if (actionLabel != null) {
            Button(
                onClick = {
                    when (status) {
                        ShizukuSetup.Status.READY -> runGrant()
                        ShizukuSetup.Status.NEEDS_PERMISSION -> {
                            if (!ShizukuSetup.requestPermission()) {
                                Toast.makeText(
                                    context,
                                    "Open Shizuku → Authorized apps → turn on Synka Studio.",
                                    Toast.LENGTH_LONG
                                ).show()
                                ShizukuSetup.openOrGetShizuku(context)
                            }
                        }
                        else -> ShizukuSetup.openOrGetShizuku(context)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.activeAccent,
                    contentColor = colors.background
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(actionLabel, fontWeight = FontWeight.SemiBold)
            }
        }

        if (!unlocked) {
            Text(
                text = "Have a PC instead? Tap to copy the ADB command.",
                color = colors.secondaryText,
                fontSize = 10.5.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Synka ADB", ShizukuSetup.adbGrantCommand(context))
                        )
                        Toast.makeText(context, "Copied ADB command", Toast.LENGTH_SHORT).show()
                    }
                    .padding(vertical = 4.dp)
            )
        }
    }
}
