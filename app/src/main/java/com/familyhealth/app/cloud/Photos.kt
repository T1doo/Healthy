package com.familyhealth.app.cloud

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import kotlin.math.max

/** Shrinks a picked photo to at most [maxSide] pixels and re-encodes it as JPEG for upload. */
object Photos {
    fun compress(context: Context, uri: Uri, maxSide: Int = 1600, quality: Int = 82): ByteArray {
        val bitmap = if (Build.VERSION.SDK_INT >= 28) {
            val source = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                val w = info.size.width
                val h = info.size.height
                val scale = maxSide.toFloat() / max(w, h)
                if (scale < 1f) decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: throw CloudException("读不了这张照片")
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    /** A centered square crop of a picked photo, [side] pixels, as JPEG: for avatars. */
    fun avatar(context: Context, uri: Uri, side: Int = 320): ByteArray {
        val full = compress(context, uri, maxSide = 900, quality = 92)
        val src = BitmapFactory.decodeByteArray(full, 0, full.size) ?: throw CloudException("读不了这张照片")
        val s = minOf(src.width, src.height)
        val square = Bitmap.createBitmap(src, (src.width - s) / 2, (src.height - s) / 2, s, s)
        val scaled = Bitmap.createScaledBitmap(square, side, side, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
        return out.toByteArray()
    }
}

/** Prepares a picked image for the sticker collection: GIFs stay animated, others shrink to 512 px. */
object StickerImages {
    fun prepare(context: Context, uri: Uri): Pair<ByteArray, String> {
        val mime = context.contentResolver.getType(uri).orEmpty()
        if (mime == "image/gif" || mime == "image/webp") {
            val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw CloudException("读不了这张图片")
            if (raw.size <= 2 * 1024 * 1024) return raw to mime
            if (mime == "image/gif") throw CloudException("动图太大了，请选 2MB 以内的")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw CloudException("读不了这张图片")
        val scale = 512f / max(decoded.width, decoded.height)
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true) else decoded
        val out = ByteArrayOutputStream()
        val alpha = bmp.hasAlpha()
        bmp.compress(if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 88, out)
        return out.toByteArray() to (if (alpha) "image/png" else "image/jpeg")
    }
}
