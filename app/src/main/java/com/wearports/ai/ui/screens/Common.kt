package com.wearports.ai.ui.screens

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight

/** Standard scrollable Wear screen: rotary + scroll indicator + optional edge button. */
@Composable
fun ListScreen(
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    edgeButton: (@Composable BoxScope.() -> Unit)? = null,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val spec = rememberTransformationSpec()
    if (edgeButton != null) {
        ScreenScaffold(scrollState = state, edgeButton = edgeButton) { padding ->
            TransformingLazyColumn(state = state, contentPadding = padding) { content(spec) }
        }
    } else {
        ScreenScaffold(scrollState = state) { padding ->
            TransformingLazyColumn(state = state, contentPadding = padding) { content(spec) }
        }
    }
}

fun Modifier.row(scope: TransformingLazyColumnItemScope, spec: TransformationSpec) =
    fillMaxWidth().transformedHeight(scope, spec)

fun TransformingLazyColumnScope.header(text: String, spec: TransformationSpec) = item {
    ListHeader(modifier = Modifier.fillMaxWidth().transformedHeight(this, spec), transformation = SurfaceTransformation(spec)) {
        Text(text, textAlign = TextAlign.Center)
    }
}

/** A list row button. [tonal] = secondary emphasis; [danger] = destructive. */
fun TransformingLazyColumnScope.action(
    spec: TransformationSpec,
    label: String,
    icon: ImageVector? = null,
    secondary: String? = null,
    tonal: Boolean = true,
    danger: Boolean = false,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) = item {
    val colors = when {
        danger -> ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer)
        tonal -> ButtonDefaults.filledTonalButtonColors()
        else -> ButtonDefaults.buttonColors()
    }
    Button(
        onClick = onClick,
        modifier = Modifier.row(this, spec),
        enabled = enabled,
        colors = colors,
        transformation = SurfaceTransformation(spec),
        icon = if (leading == null && icon == null) null else {
            { if (leading != null) leading() else Icon(icon!!, contentDescription = null) }
        },
        secondaryLabel = secondary?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
    ) { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

fun TransformingLazyColumnScope.toggle(
    spec: TransformationSpec,
    label: String,
    checked: Boolean,
    secondary: String? = null,
    onChange: (Boolean) -> Unit,
) = item {
    SwitchButton(
        checked = checked,
        onCheckedChange = onChange,
        modifier = Modifier.row(this, spec),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = secondary?.let { { Text(it, maxLines = 3) } },
    ) { Text(label, maxLines = 2) }
}

fun TransformingLazyColumnScope.note(spec: TransformationSpec, text: String, error: Boolean = false) = item {
    Text(
        text,
        modifier = Modifier.row(this, spec).padding(horizontal = 12.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

fun relativeTime(t: Long): String {
    val d = (System.currentTimeMillis() - t) / 1000
    return when {
        d < 60 -> "agora"
        d < 3600 -> "há ${d / 60} min"
        d < 86_400 -> "há ${d / 3600} h"
        else -> "há ${d / 86_400} d"
    }
}
