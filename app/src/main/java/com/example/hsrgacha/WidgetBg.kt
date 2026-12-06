package com.example.hsrgacha

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/** ウィジェット背景: 端末の画像を選んで切り抜き、グラデーションと角丸をかけて表示する */
object WidgetBg {
    const val RATIO = 340f / 140f
    private const val W = 960

    private fun file(ctx: Context) = File(ctx.filesDir, "widget_crop.jpg")
    fun hasCustom(ctx: Context) = file(ctx).exists()

    fun scrim(ctx: Context): Int = ctx.getSharedPreferences("hsr", Context.MODE_PRIVATE).getInt("scrim", 90)
    fun setScrim(ctx: Context, v: Int) {
        ctx.getSharedPreferences("hsr", Context.MODE_PRIVATE).edit().putInt("scrim", v).apply()
    }

    fun reset(ctx: Context) { file(ctx).delete() }

    /** 選んだ画像を、縮小しつつ向きを直して読み込む */
    fun decode(ctx: Context, uri: Uri): Bitmap? {
        return try {
            val cr = ctx.contentResolver
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            var sample = 1
            while (o.outWidth / sample > 2400 || o.outHeight / sample > 2400) sample *= 2
            val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) } ?: return null
            val deg = cr.openInputStream(uri)?.use {
                try {
                    when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                        6 -> 90
                        3 -> 180
                        8 -> 270
                        else -> 0
                    }
                } catch (e: Exception) { 0 }
            } ?: 0
            if (deg == 0) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
        } catch (e: Exception) {
            null
        }
    }

    /** 切り抜き範囲(元画像の座標)を保存する */
    fun saveCrop(ctx: Context, src: Bitmap, left: Float, top: Float, w: Float, h: Float) {
        val outH = (W / RATIO).toInt()
        val out = Bitmap.createBitmap(W, outH, Bitmap.Config.ARGB_8888)
        val l = left.toInt().coerceIn(0, src.width - 1)
        val t = top.toInt().coerceIn(0, src.height - 1)
        val r = (left + w).toInt().coerceIn(l + 1, src.width)
        val b = (top + h).toInt().coerceIn(t + 1, src.height)
        Canvas(out).drawBitmap(src, Rect(l, t, r, b), Rect(0, 0, W, outH), Paint(Paint.FILTER_BITMAP_FLAG))
        FileOutputStream(file(ctx)).use { out.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    /** 保存済みの切り抜きに、左側のグラデーションと角丸をかけた画像を返す(なければnull) */
    fun render(ctx: Context): Bitmap? {
        val f = file(ctx)
        if (!f.exists()) return null
        val src = BitmapFactory.decodeFile(f.path) ?: return null
        val bmp = src.copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(bmp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val a = scrim(ctx) * 255 / 100
        val p = Paint().apply {
            shader = LinearGradient(0f, 0f, w * 0.64f, 0f, Color.argb(a, 38, 30, 84), Color.argb(0, 38, 30, 84), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, p)
        val radius = 18f * w / 340f
        val mask = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(mask).drawRoundRect(RectF(0f, 0f, w, h), radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        c.drawBitmap(mask, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
        return bmp
    }
}
