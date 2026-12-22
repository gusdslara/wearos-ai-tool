package com.wearports.ai.wear

import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.wrap
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.Image
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.protolayout.TimelineBuilders.TimelineEntry
import androidx.wear.protolayout.material.Colors
import androidx.wear.protolayout.material.Text
import androidx.wear.protolayout.material.Typography
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.wearports.ai.AiApp
import com.wearports.ai.MainActivity
import com.wearports.ai.R
import com.wearports.ai.core.JobStatus
import com.wearports.ai.core.Provider

/** Wear OS Tile: quick access to Gemini, ChatGPT, Perplexity and one-tap voice chat. */
class AiTileService : TileService() {

    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<Tile> =
        CallbackToFutureAdapter.getFuture { completer ->
            val app = AiApp.instance
            val running = app.store.jobs.value.count { it.status == JobStatus.RUNNING }
            val last = Provider.of(app.prefs.state.value.lastProvider)

            val subtitle = when {
                running > 0 -> "$running em andamento"
                else -> "Toque para falar com ${last.label}"
            }

            val root = Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(argb(0xFF000000.toInt()))
                                .build()
                        )
                        .build()
                )
                .addContent(
                    Column.Builder()
                        .setWidth(expand())
                        .setHeight(wrap())
                        .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                        .addContent(
                            Text.Builder(this, "AI Wear")
                                .setTypography(Typography.TYPOGRAPHY_TITLE3)
                                .setColor(argb(0xFFECEBE8.toInt()))
                                .build()
                        )
                        .addContent(Spacer.Builder().setHeight(dp(4f)).build())
                        .addContent(
                            Text.Builder(this, subtitle)
                                .setTypography(Typography.TYPOGRAPHY_CAPTION2)
                                .setColor(argb(0xFFA5A39E.toInt()))
                                .build()
                        )
                        .addContent(Spacer.Builder().setHeight(dp(14f)).build())
                        .addContent(
                            Row.Builder()
                                .setWidth(wrap())
                                .setHeight(wrap())
                                .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                                .addContent(providerButton(Provider.GEMINI, "ic_gemini"))
                                .addContent(Spacer.Builder().setWidth(dp(10f)).build())
                                .addContent(providerButton(Provider.OPENAI, "ic_chatgpt"))
                                .addContent(Spacer.Builder().setWidth(dp(10f)).build())
                                .addContent(providerButton(Provider.PERPLEXITY, "ic_perplexity"))
                                .build()
                        )
                        .addContent(Spacer.Builder().setHeight(dp(12f)).build())
                        .addContent(
                            Box.Builder()
                                .setWidth(dp(128f))
                                .setHeight(dp(36f))
                                .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                                .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                                .setModifiers(
                                    ModifiersBuilders.Modifiers.Builder()
                                        .setBackground(
                                            ModifiersBuilders.Background.Builder()
                                                .setColor(argb(0xFFE8DCC4.toInt()))
                                                .setCorner(
                                                    ModifiersBuilders.Corner.Builder()
                                                        .setRadius(dp(18f))
                                                        .build()
                                                )
                                                .build()
                                        )
                                        .setClickable(launchClickable(last, quickTalk = true))
                                        .build()
                                )
                                .addContent(
                                    Text.Builder(this, "Falar agora")
                                        .setTypography(Typography.TYPOGRAPHY_BUTTON)
                                        .setColor(argb(0xFF0B0B0C.toInt()))
                                        .build()
                                )
                                .build()
                        )
                        .build()
                )
                .build()

            val tile = Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setFreshnessIntervalMillis(60_000L * 15)
                .setTileTimeline(
                    Timeline.Builder()
                        .addTimelineEntry(
                            TimelineEntry.Builder()
                                .setLayout(Layout.Builder().setRoot(root).build())
                                .build()
                        )
                        .build()
                )
                .build()
            completer.set(tile)
            "ai-tile"
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> =
        CallbackToFutureAdapter.getFuture { completer ->
            val resources = ResourceBuilders.Resources.Builder()
                .setVersion(RESOURCES_VERSION)
                .addIdToImageMapping("ic_gemini", drawableRes(R.drawable.ic_gemini))
                .addIdToImageMapping("ic_chatgpt", drawableRes(R.drawable.ic_chatgpt))
                .addIdToImageMapping("ic_perplexity", drawableRes(R.drawable.ic_perplexity))
                .build()
            completer.set(resources)
            "ai-tile-res"
        }

    private fun providerButton(p: Provider, resId: String): LayoutElementBuilders.LayoutElement =
        Box.Builder()
            .setWidth(dp(46f))
            .setHeight(dp(46f))
            .setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            .setVerticalAlignment(VERTICAL_ALIGN_CENTER)
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setBackground(
                        ModifiersBuilders.Background.Builder()
                            .setColor(argb(0xFF1A1B1D.toInt()))
                            .setCorner(
                                ModifiersBuilders.Corner.Builder().setRadius(dp(23f)).build()
                            )
                            .build()
                    )
                    .setClickable(launchClickable(p, quickTalk = true))
                    .build()
            )
            .addContent(
                Image.Builder()
                    .setResourceId(resId)
                    .setWidth(dp(24f))
                    .setHeight(dp(24f))
                    .build()
            )
            .build()

    private fun launchClickable(p: Provider, quickTalk: Boolean): ModifiersBuilders.Clickable {
        val action = ActionBuilders.LaunchAction.Builder()
            .setAndroidActivity(
                ActionBuilders.AndroidActivity.Builder()
                    .setPackageName(packageName)
                    .setClassName(MainActivity::class.java.name)
                    .addKeyToExtraMapping(
                        MainActivity.EXTRA_PROVIDER,
                        ActionBuilders.AndroidStringExtra.Builder().setValue(p.id).build()
                    )
                    .addKeyToExtraMapping(
                        MainActivity.EXTRA_QUICK_TALK,
                        ActionBuilders.AndroidBooleanExtra.Builder().setValue(quickTalk).build()
                    )
                    .build()
            )
            .build()
        return ModifiersBuilders.Clickable.Builder()
            .setId("launch_${p.id}")
            .setOnClick(action)
            .build()
    }

    private fun drawableRes(id: Int): ResourceBuilders.ImageResource =
        ResourceBuilders.ImageResource.Builder()
            .setAndroidResourceByResId(
                ResourceBuilders.AndroidImageResourceByResId.Builder()
                    .setResourceId(id)
                    .build()
            )
            .build()

    companion object {
        private const val RESOURCES_VERSION = "1"
    }
}
