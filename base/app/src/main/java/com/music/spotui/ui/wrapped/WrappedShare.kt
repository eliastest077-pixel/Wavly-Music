package com.music.spotui.ui.wrapped

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Share your Wrapped": a 1080x1920 story card written to cache/shared/ and handed out through the
 * existing FileProvider (see AndroidManifest and res/xml/file_paths.xml), the same way [com.music.spotui.
 * ui.components.ShareCard] shares a song. All text is already localised by the caller; this object
 * only lays it out, so the scenes and the card never drift apart.
 */
object WrappedShare {

    data class Card(
        val kicker: String,
        val headline: String,
        val headlineLabel: String,
        val topArtist: String,
        val topTrack: String,
        val archetype: String,
        /** Accent of the app, as an ARGB int. */
        val accent: Int,
        val chooserTitle: String,
    )

    private const val W = 1080
    private const val H = 1920

    /** Renders and shares the card; does nothing if the image cannot be produced. */
    suspend fun share(context: Context, card: Card) {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = render(card)
                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                File(dir, "revera_wrapped.png").also { out ->
                    out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }.getOrNull()
        } ?: return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, card.chooserTitle).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    private fun render(card: Card): Bitmap {
        val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        canvas.drawColor(Color.rgb(8, 8, 13))
        paint.shader = LinearGradient(
            0f, 0f, 0f, H.toFloat(),
            intArrayOf(
                ColorUtils.blendARGB(card.accent, Color.BLACK, 0.35f),
                Color.rgb(22, 16, 32),
                Color.rgb(6, 6, 10),
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, W.toFloat(), H.toFloat(), paint)
        paint.shader = null

        val kicker = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = card.accent
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.14f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(card.kicker.uppercase(), W / 2f, 210f, kicker)

        val headline = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 190f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(card.headline, W / 2f, 520f, headline)

        val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(190, 255, 255, 255)
            textSize = 48f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(card.headlineLabel, W / 2f, 600f, label)

        var y = 820f
        y = row(canvas, card.topArtist, y)
        y = row(canvas, card.topTrack, y + 20f)
        row(canvas, card.archetype, y + 20f)

        val mark = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 255, 255, 255)
            textSize = 40f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.16f
        }
        canvas.drawText("REVERA", W / 2f, H - 170f, mark)
        return out
    }

    /** One centred line of the summary, grown to at most two lines and ellipsised. */
    private fun row(canvas: Canvas, text: String, top: Float): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(235, 255, 255, 255)
            textSize = 50f
        }
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, W - 200)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()
        canvas.save()
        canvas.translate(100f, top)
        layout.draw(canvas)
        canvas.restore()
        return top + layout.height
    }
}
