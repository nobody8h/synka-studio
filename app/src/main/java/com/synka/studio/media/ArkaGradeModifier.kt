package com.synka.studio.media

import android.graphics.RenderEffect
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import com.synka.studio.ArkaParams
import com.synka.studio.ArkaShader

/**
 * Applies the FULL Classic Arka grade (8 hue bands: sat/hue/lum, solo/mute, 5-zone Tone EQ,
 * mood globes, warmth/tint, paper, dimmer, RGB trim) to whatever this layer draws.
 *
 * Works here because Synka renders these pixels itself. AGSL needs Android 13 (API 33);
 * older phones simply show the ungraded image.
 */
@Composable
fun Modifier.synkaArkaGrade(params: ArkaParams, enabled: Boolean): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return this

    val shader = remember { ArkaShader.createRuntimeShader() }
    val effect = remember(shader, params) {
        ArkaShader.bindUniforms(shader, params)
        RenderEffect.createRuntimeShaderEffect(shader, ArkaShader.INPUT_SHADER_NAME)
            .asComposeRenderEffect()
    }
    return this.graphicsLayer { renderEffect = effect }
}
