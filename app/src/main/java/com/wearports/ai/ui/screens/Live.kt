package com.wearports.ai.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Mic
import com.composables.icons.lucide.Phone
import com.composables.icons.lucide.X
import com.wearports.ai.AiApp
import com.wearports.ai.core.Prefs
import com.wearports.ai.core.Provider
import com.wearports.ai.live.LiveCall
import com.wearports.ai.live.LiveState
import com.wearports.ai.ui.ProviderLogo
import com.wearports.ai.ui.hasMic
import com.wearports.ai.ui.rememberWithMic

@Composable
fun LiveScreen(nav: NavController, p: Provider) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var call by remember { mutableStateOf<LiveCall?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    var startError by remember { mutableStateOf<String?>(null) }

    val start = rememberWithMic(onDenied = { permissionDenied = true }) {
        val app = AiApp.instance
        runCatching {
            LiveCall(
                scope, p, app.ai.liveKey(p), app.ai.liveModel(p),
                system = Prefs.WATCH_SYSTEM_PROMPT + " Esta é uma conversa por voz: fale de forma natural e breve.",
                allowBargeIn = app.prefs.state.value.allowBargeIn,
            ).also { it.start(); call = it }
        }.onFailure { startError = it.message ?: "Não foi possível iniciar" }
    }

    DisposableEffect(Unit) {
        start() // asks for the mic permission first when missing
        val w = (ctx as? Activity)?.window
        w?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            call?.end()
            w?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val c = call
    if (c == null) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                when {
                    permissionDenied -> "A chamada precisa do microfone. Permita em Ajustes > Apps > AI Wear."
                    startError != null -> startError!!
                    else -> "Preparando…"
                },
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val state by c.state.collectAsState()
    val level by c.level.collectAsState()
    val lines by c.lines.collectAsState()
    val error by c.error.collectAsState()
    val muted by c.muted.collectAsState()
    val haptics = LocalHapticFeedback.current
    var elapsedSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(state) {
        if (state == LiveState.LISTENING && elapsedSec == 0) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    LaunchedEffect(state == LiveState.LISTENING || state == LiveState.SPEAKING || state == LiveState.THINKING) {
        while (state == LiveState.LISTENING || state == LiveState.SPEAKING || state == LiveState.THINKING) {
            kotlinx.coroutines.delay(1000)
            elapsedSec++
        }
    }
    val timer = "%02d:%02d".format(elapsedSec / 60, elapsedSec % 60)

    val pulse = rememberInfiniteTransition(label = "pulse")
    val breathe by pulse.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "breathe")
    val talking by animateFloatAsState(if (state == LiveState.LISTENING) 1f + level * 0.25f else 1f, label = "lvl")
    val orbScale = when (state) {
        LiveState.SPEAKING, LiveState.THINKING, LiveState.CONNECTING -> breathe
        else -> talking
    }
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val hPad = (maxWidth * 0.12f).coerceIn(18.dp, 30.dp)
        val vPad = (maxHeight * 0.09f).coerceIn(14.dp, 24.dp)
        val orbOuter = (minOf(maxWidth, maxHeight) * 0.37f).coerceIn(64.dp, 84.dp)
        val orbInner = orbOuter * 0.68f
        Column(
            Modifier.fillMaxSize().padding(horizontal = hPad, vertical = vPad),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProviderLogo(p, 16.dp)
                Text(
                    "  " + when (state) {
                        LiveState.CONNECTING -> "Conectando…"
                        LiveState.LISTENING -> if (muted) "Mudo · $timer" else "Ouvindo · $timer"
                        LiveState.THINKING -> "Pensando · $timer"
                        LiveState.SPEAKING -> "Falando · $timer"
                        LiveState.ERROR -> "Erro"
                        LiveState.ENDED -> "Encerrada"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Box(Modifier.size(orbOuter), contentAlignment = Alignment.Center) {
                Box(Modifier.size(orbOuter).scale(orbScale).clip(CircleShape).background(accent.copy(alpha = 0.18f)))
                Box(Modifier.size(orbInner).scale(if (state == LiveState.SPEAKING) breathe else 1f).clip(CircleShape)
                    .background(if (state == LiveState.ERROR) MaterialTheme.colorScheme.error else accent))
            }

            val caption = error?.takeIf { state == LiveState.ERROR }
                ?: lines.lastOrNull()?.let { (if (it.fromUser) "Você: " else "") + it.text }
                ?: "Fale quando quiser. Fones Bluetooth dão áudio melhor."
            Text(
                caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = if (state == LiveState.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalIconButton(onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    c.muted.value = !muted
                }) {
                    Icon(if (muted) Lucide.X else Lucide.Mic, if (muted) "Ativar microfone" else "Silenciar microfone")
                }
                FilledIconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        c.end(); nav.popBackStack()
                    },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                ) { Icon(Lucide.Phone, "Encerrar chamada") }
            }
        }
    }
}
