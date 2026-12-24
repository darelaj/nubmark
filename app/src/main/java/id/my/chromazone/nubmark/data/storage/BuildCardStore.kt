package id.my.chromazone.nubmark.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import id.my.chromazone.nubmark.R
import id.my.chromazone.nubmark.domain.model.BuildCardContent
import id.my.chromazone.nubmark.domain.repository.BuildCardRenderer
import id.my.chromazone.nubmark.ui.theme.NubmarkBlue
import id.my.chromazone.nubmark.ui.theme.NubmarkBlueTint
import id.my.chromazone.nubmark.ui.theme.NubmarkInk
import id.my.chromazone.nubmark.ui.theme.NubmarkMuted
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val WIDTH = 1080
private const val PADDING = 56
private const val TEXT_WIDTH = WIDTH - 2 * PADDING
private const val BRAND_MARK_SIZE = 52
private val KeepFor = Duration.ofDays(1)

/**
 * Draws build cards in pixels, so the text size and screen density of the device do not change them.
 * `res/xml/share_paths.xml` lets other apps read [DIRECTORY] and nothing else in the cache.
 */
internal class BuildCardStore(
    private val context: Context,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher,
) : BuildCardRenderer {
    override suspend fun render(content: BuildCardContent): File = withContext(dispatcher) {
        val directory = File(context.cacheDir, DIRECTORY)
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Could not create the card directory.")
        // Another app may still be reading a recent card.
        val oldest = clock.millis() - KeepFor.toMillis()
        directory.listFiles().orEmpty().filter { it.lastModified() < oldest }.forEach(File::delete)

        val photo = content.photoPath?.let { BitmapFactory.decodeFile(File(context.filesDir, it).path) }
        try {
            val card = draw(content, photo)
            try {
                val file = File(directory, "nubmark-${UUID.randomUUID()}.jpg")
                val saved = file.outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                if (!saved) throw IOException("Could not encode the card.")
                file
            } finally {
                card.recycle()
            }
        } finally {
            photo?.recycle()
        }
    }

    private fun draw(content: BuildCardContent, photo: Bitmap?): Bitmap {
        val ink = NubmarkInk.toArgb()
        val muted = NubmarkMuted.toArgb()
        val name = textLayout(content.name, 60f, ink, bold = true, lines = 2)
        val details = textLayout(content.details, 34f, muted, lines = 2)
        val factWidth = TEXT_WIDTH / content.facts.size.coerceAtLeast(1)
        val facts = content.facts.map { fact ->
            textLayout(fact.label, 28f, muted, width = factWidth) to
                textLayout(fact.value, 40f, ink, bold = true, width = factWidth)
        }
        val tagline = textLayout(
            content.tagline, 28f, muted, width = TEXT_WIDTH / 2, align = Layout.Alignment.ALIGN_OPPOSITE,
        )

        // The height follows the photo between 4:3 and 4:5, so a standing kit keeps its head and feet.
        val photoHeight = photo?.let { (WIDTH.toFloat() * it.height / it.width).roundToInt() }
            ?.coerceIn(WIDTH * 3 / 4, WIDTH * 5 / 4)
            ?: (WIDTH * 3 / 4)
        val detailsTop = photoHeight + 48 + name.height + 12
        val factsTop = detailsTop + details.height + 36
        val factsHeight = facts.maxOfOrNull { (label, value) -> label.height + 4 + value.height + 40 } ?: 0
        val brandTop = factsTop + factsHeight
        val height = brandTop + BRAND_MARK_SIZE + 48

        val card = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        canvas.drawColor(Color.WHITE)
        canvas.drawPhoto(photo, photoHeight)
        canvas.drawText(name, PADDING, photoHeight + 48)
        canvas.drawText(details, PADDING, detailsTop)
        facts.forEachIndexed { index, (label, value) ->
            val left = PADDING + index * factWidth
            canvas.drawText(label, left, factsTop)
            canvas.drawText(value, left, factsTop + label.height + 4)
        }
        canvas.drawBrand(brandTop)
        canvas.drawText(tagline, WIDTH - PADDING - tagline.width, brandTop + (BRAND_MARK_SIZE - tagline.height) / 2)
        return card
    }

    private fun Canvas.drawPhoto(photo: Bitmap?, height: Int) {
        val target = Rect(0, 0, WIDTH, height)
        if (photo == null) {
            drawRect(target, Paint().apply { color = NubmarkBlueTint.toArgb() })
            drawBrandMark(Rect(WIDTH / 2 - 140, height / 2 - 140, WIDTH / 2 + 140, height / 2 + 140))
            return
        }
        val scale = maxOf(WIDTH.toFloat() / photo.width, height.toFloat() / photo.height)
        val sourceWidth = (WIDTH / scale).roundToInt().coerceIn(1, photo.width)
        val sourceHeight = (height / scale).roundToInt().coerceIn(1, photo.height)
        val left = (photo.width - sourceWidth) / 2
        val top = (photo.height - sourceHeight) / 2
        val source = Rect(left, top, left + sourceWidth, top + sourceHeight)
        drawBitmap(photo, source, target, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    /** The mark and two-tone wordmark from the Home header. */
    private fun Canvas.drawBrand(top: Int) {
        drawBrandMark(Rect(PADDING, top, PADDING + BRAND_MARK_SIZE, top + BRAND_MARK_SIZE))
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 42f
            typeface = Typeface.DEFAULT_BOLD
        }
        val name = context.getString(R.string.app_name)
        val start = name.dropLast(4)
        val left = PADDING + BRAND_MARK_SIZE + 14f
        val baseline = top + (BRAND_MARK_SIZE - paint.ascent() - paint.descent()) / 2
        paint.color = NubmarkInk.toArgb()
        drawText(start, left, baseline, paint)
        val startWidth = paint.measureText(start)
        paint.color = NubmarkBlue.toArgb()
        drawText(name.takeLast(4), left + startWidth, baseline, paint)
    }

    private fun Canvas.drawBrandMark(bounds: Rect) {
        val mark = ContextCompat.getDrawable(context, R.drawable.ic_brand_mark) ?: return
        mark.bounds = bounds
        mark.draw(this)
    }

    internal companion object {
        const val DIRECTORY = "shared"
    }
}

private fun textLayout(
    text: String,
    pixels: Float,
    textColor: Int,
    bold: Boolean = false,
    lines: Int = 1,
    width: Int = TEXT_WIDTH,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    paint.textSize = pixels
    paint.color = textColor
    paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(align)
        .setMaxLines(lines)
        .setEllipsize(TextUtils.TruncateAt.END)
        .build()
}

private fun Canvas.drawText(layout: StaticLayout, left: Int, top: Int) {
    save()
    translate(left.toFloat(), top.toFloat())
    layout.draw(this)
    restore()
}
