package com.postalachievers.app.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import com.postalachievers.app.Api
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStream

/** Notes watermark settings from Admin → Security (same as the website): logo + credit line, centred on every page. */
class NotesWm(val enabled: Boolean, val download: Boolean, val credit: String, val logo: Bitmap?)

object NotesWatermark {
    @Volatile private var cached: NotesWm? = null

    suspend fun load(config: JSONObject?): NotesWm {
        cached?.let { return it }
        val cfg = config ?: try { Api.get("config") } catch (e: Exception) { JSONObject() }
        val on = cfg.optBoolean("notes_watermark", true)
        val logo = if (on) cfg.s("notes_logo")?.let { url ->
            try { val b = Api.fetchUrl(url); withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size) } } catch (e: Exception) { null }
        } else null
        return NotesWm(on, cfg.optBoolean("notes_download", false), cfg.s("notes_credit") ?: "", logo).also { if (!on || logo != null) cached = it }
    }

    /** Draws the light logo + credit line on a rendered page, exactly like the website viewer. */
    fun stamp(page: Bitmap, wm: NotesWm) {
        if (!wm.enabled) return
        val c = Canvas(page); val w = page.width.toFloat(); val h = page.height.toFloat()
        val lw = w * 0.58f
        val lh = wm.logo?.let { lw * it.height / it.width } ?: (w * 0.2f)
        val x = (w - lw) / 2f; val y = (h - lh) / 2f - h * 0.015f
        wm.logo?.let { logo ->
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = (0.13f * 255).toInt() }
            c.drawBitmap(logo, null, android.graphics.RectF(x, y, x + lw, y + lh), p)
        }
        if (wm.credit.isNotBlank()) {
            val fs = maxOf(11f, w * 0.034f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.rgb(0x4a, 0x4f, 0x61); alpha = (0.34f * 255).toInt()
                textSize = fs; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD); textAlign = Paint.Align.CENTER
            }
            c.drawText(wm.credit, w / 2f, y + lh + fs * 0.7f + fs, p)
        }
    }

    /** Writes a copy of the PDF with the logo watermark on every page (text stays selectable, like the website download). */
    suspend fun export(ctx: Context, pdf: ByteArray, wm: NotesWm, out: OutputStream) = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(ctx.applicationContext)
        PDDocument.load(pdf).use { doc ->
            if (doc.isEncrypted) doc.isAllSecurityToBeRemoved = true
            if (wm.enabled) {
                val img = wm.logo?.let { LosslessFactory.createFromImage(doc, it) }
                val font = PDType1Font.HELVETICA_BOLD
                val credit = wm.credit.filter { it.code in 32..126 }   // the built-in PDF font only has Latin letters
                for (page in doc.pages) {
                    val box = page.cropBox ?: page.mediaBox
                    val W = box.width; val H = box.height
                    val lw = W * 0.58f
                    val lh = if (img != null) lw * img.height / img.width else W * 0.2f
                    val x = box.lowerLeftX + (W - lw) / 2f
                    val y = box.lowerLeftY + (H - lh) / 2f + H * 0.015f
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        if (img != null) {
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.13f })
                            cs.drawImage(img, x, y, lw, lh)
                            cs.restoreGraphicsState()
                        }
                        if (credit.isNotBlank()) {
                            val fs = maxOf(8f, W * 0.03f)
                            val tw = font.getStringWidth(credit) / 1000f * fs
                            cs.saveGraphicsState()
                            cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.32f })
                            cs.setNonStrokingColor(0.29f, 0.31f, 0.38f)
                            cs.beginText(); cs.setFont(font, fs)
                            cs.newLineAtOffset(box.lowerLeftX + (W - tw) / 2f, y - fs * 1.7f)
                            cs.showText(credit); cs.endText()
                            cs.restoreGraphicsState()
                        }
                    }
                }
            }
            doc.save(out)
        }
    }
}
