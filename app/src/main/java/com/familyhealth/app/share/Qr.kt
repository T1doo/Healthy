package com.familyhealth.app.share

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.security.SecureRandom

object Qr {
    /** The QR modules of [text], one Boolean per module, highest error correction so 豚豚 can sit in the middle. */
    fun matrix(text: String): List<BooleanArray> {
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 0)
        val bits = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
        return (0 until bits.height).map { y -> BooleanArray(bits.width) { x -> bits[x, y] } }
    }
}

object ShareLink {
    /** The page a family member's phone opens after scanning; the token stays after # so it never reaches a server log. */
    const val PAGE = "https://t1doo.github.io/Healthy/s/"

    fun url(token: String) = "$PAGE#$token"

    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789"

    /** 18 random characters (about 104 bits): nobody can guess another poster's link. */
    fun newToken(): String {
        val r = SecureRandom()
        return String(CharArray(18) { ALPHABET[r.nextInt(ALPHABET.length)] })
    }

    /** The token from tuntun://share/<token> or from the web page's link. */
    fun tokenFrom(uri: android.net.Uri?): String? {
        uri ?: return null
        val t = when {
            uri.scheme == "tuntun" && uri.host == "share" -> uri.lastPathSegment
            uri.scheme == "https" && uri.host == "t1doo.github.io" -> uri.fragment
            else -> null
        }
        return t?.takeIf { it.length in 16..64 && it.all { c -> c.isLetterOrDigit() } }
    }
}
