package com.gitdailer.feature.calls.stats

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.gitdailer.data.calllog.stats.Wrapped
import com.gitdailer.feature.calls.R
import java.text.NumberFormat

/**
 * The share image at the end of "Play your year": totals only (no names or numbers of other people),
 * on a gradient that follows the accent colour. Drawn on the phone; nothing is uploaded.
 */
internal object WrappedCard {
    fun draw(context: Context, w: Wrapped, accent: Int, width: Int): Bitmap {
        val height = width * 5 / 4
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val u = width / 1080f
        val hsv = FloatArray(3).also { Color.colorToHSV(accent, it) }
        fun hue(d: Float) = Color.HSVToColor(floatArrayOf((hsv[0] + d) % 360f, hsv[1].coerceIn(0.55f, 0.9f), hsv[2].coerceIn(0.55f, 0.85f)))
        val bg = Paint().apply { shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), intArrayOf(hue(0f), hue(40f), hue(90f)), null, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
        val glow = Paint().apply { shader = RadialGradient(width * 0.8f, height * 0.2f, width * 0.7f, Color.argb(90, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glow)

        val nf = NumberFormat.getIntegerInstance()
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val title = Paint(white).apply { textSize = 64 * u; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        c.drawText(context.getString(R.string.story_card_title, w.year), 80 * u, 170 * u, title)

        val big = Paint(white).apply { textSize = 150 * u; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val small = Paint(white).apply { textSize = 44 * u; alpha = 220 }
        val rows = listOf(
            nf.format(w.calls) to context.getString(R.string.story_calls_unit),
            nf.format(w.talkSeconds / 3600) to context.getString(R.string.story_hours_unit),
            nf.format(w.people) to context.getString(R.string.story_people_unit),
        )
        val tile = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 255, 255, 255) }
        rows.forEachIndexed { i, (value, unit) ->
            val top = (250 + i * 280) * u
            c.drawRoundRect(RectF(60 * u, top, width - 60 * u, top + 240 * u), 48 * u, 48 * u, tile)
            c.drawText(value, 100 * u, top + 165 * u, big)
            c.drawText(unit, 100 * u + big.measureText(value) + 24 * u, top + 160 * u, small)
        }
        val foot = Paint(white).apply { textSize = 36 * u; alpha = 200 }
        c.drawText(context.getString(R.string.story_card_foot), 80 * u, height - 70 * u, foot)
        return bmp
    }
}
