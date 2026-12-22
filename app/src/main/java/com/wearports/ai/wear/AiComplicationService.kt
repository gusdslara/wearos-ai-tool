package com.wearports.ai.wear

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.wearports.ai.MainActivity
import com.wearports.ai.R

/** Quick-talk watch face complication: one tap jumps straight to voice chat. */
class AiComplicationService : SuspendingComplicationDataSourceService() {

    private fun tapIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_QUICK_TALK, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            1001,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = buildData(type, null)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? =
        buildData(request.complicationType, tapIntent())

    private fun buildData(type: ComplicationType, tap: PendingIntent?): ComplicationData? {
        val desc = PlainComplicationText.Builder("Falar com AI Wear").build()
        val icon = Icon.createWithResource(this, R.drawable.ic_ai_logo)
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(
                PlainComplicationText.Builder("IA").build(),
                desc,
            )
                .setMonochromaticImage(MonochromaticImage.Builder(icon).build())
                .setTapAction(tap)
                .build()

            ComplicationType.MONOCHROMATIC_IMAGE -> MonochromaticImageComplicationData.Builder(
                MonochromaticImage.Builder(icon).build(),
                desc,
            )
                .setTapAction(tap)
                .build()

            ComplicationType.SMALL_IMAGE -> SmallImageComplicationData.Builder(
                SmallImage.Builder(icon, SmallImageType.ICON).build(),
                desc,
            )
                .setTapAction(tap)
                .build()

            else -> null
        }
    }
}
