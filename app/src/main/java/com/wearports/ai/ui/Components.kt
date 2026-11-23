package com.wearports.ai.ui

import android.Manifest
import android.app.Activity
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.wearports.ai.core.Provider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProviderLogo(p: Provider, size: Dp = 24.dp) =
    Image(painterResource(p.icon), contentDescription = null, modifier = Modifier.size(size))

/**
 * Wear's standard text entry (keyboard, handwriting, voice, or "type on phone" on Galaxy Watch).
 * Returns a launcher: call it with a label and optional prefilled text.
 */
@Composable
fun rememberTextInput(onText: (String) -> Unit): (label: String, initial: String?) -> Unit {
    val cb = rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val text = r.data?.let { RemoteInput.getResultsFromIntent(it)?.getCharSequence("text")?.toString() }
        if (!text.isNullOrBlank()) cb.value(text.trim())
    }
    return remember {
        { label, initial ->
            val ri = RemoteInput.Builder("text").setLabel(label).build()
            val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
            RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(ri))
            if (!initial.isNullOrEmpty()) RemoteInputIntentHelper.putTitleExtra(intent, initial)
            launcher.launch(intent)
        }
    }
}

fun hasMic(ctx: Context) =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Runs [action] once RECORD_AUDIO is granted, asking for it first if needed. */
@Composable
fun rememberWithMic(onDenied: () -> Unit, action: () -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val act = rememberUpdatedState(action)
    val denied = rememberUpdatedState(onDenied)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) act.value() else denied.value()
    }
    return remember {
        { if (hasMic(ctx)) act.value() else launcher.launch(Manifest.permission.RECORD_AUDIO) }
    }
}

/** Opens a URL or deep link on the paired phone. Returns false when no phone is reachable. */
suspend fun openOnPhone(ctx: Context, url: String, nodeId: String? = null): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        RemoteActivityHelper(ctx).startRemoteActivity(intent, nodeId).get()
        true
    }.getOrDefault(false)
}
