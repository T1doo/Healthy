package com.familyhealth.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.familyhealth.app.cloud.CloudConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * A person's picture. Stored as a short text so it fits in settings and in the cloud profile:
 * - "" : the first character of the name on the member's color
 * - "pose:Hello" : one of the preset 豚豚 avatars
 * - "img:<path>" : a photo the person uploaded, in the public `avatars` bucket
 * - "file:<path>" : a photo kept on this phone only (not signed in yet)
 */
object Avatars {
    /** Preset 豚豚 avatars: a pose on a soft background. */
    data class Preset(val id: String, val pose: Pose, val top: Color, val bottom: Color)

    val presets = listOf(
        Preset("hello", Pose.Hello, Color(0xFFECF7E4), Color(0xFFCDEAC0)),
        Preset("cheer", Pose.Cheer, Color(0xFFFFF3D6), Color(0xFFFFDE9E)),
        Preset("love", Pose.Love, Color(0xFFFFEAF1), Color(0xFFFFC7DA)),
        Preset("drink", Pose.Drink, Color(0xFFE7F2FF), Color(0xFFBFDDFF)),
        Preset("eat", Pose.Eat, Color(0xFFFFF0E0), Color(0xFFFFD3A8)),
        Preset("think", Pose.Think, Color(0xFFF1ECFE), Color(0xFFD9CCFB)),
        Preset("peek", Pose.Peek, Color(0xFFE2F7F8), Color(0xFFB5E9EC)),
        Preset("goodnight", Pose.Goodnight, Color(0xFFEEEEFC), Color(0xFFCACAF5)),
        Preset("exercise", Pose.Exercise, Color(0xFFE6F8EA), Color(0xFFBDEBC8)),
        Preset("wakeup", Pose.Wakeup, Color(0xFFFFF6DB), Color(0xFFFFE7A1)),
        Preset("bust", Pose.Bust, Color(0xFFECF7E4), Color(0xFFCDEAC0)),
        Preset("rehab", Pose.Rehab, Color(0xFFFFEDE6), Color(0xFFFFCDB8)),
    )

    fun preset(spec: String): Preset? =
        if (spec.startsWith("pose:")) presets.firstOrNull { it.id == spec.removePrefix("pose:") } else null

    fun publicUrl(path: String) = "${CloudConfig.URL}/storage/v1/object/public/avatars/$path"

    private val _byUser = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Avatar of each person we know about, by user id. Filled from the family list and from settings. */
    val byUser: StateFlow<Map<String, String>> = _byUser

    fun put(userId: String, spec: String) {
        if (_byUser.value[userId] != spec) _byUser.value = _byUser.value + (userId to spec)
    }

    fun putAll(map: Map<String, String>) {
        _byUser.value = _byUser.value + map
    }

    private val memory = HashMap<String, ImageBitmap>()

    /** Loads a photo avatar, from memory, then the phone's cache, then the network. */
    suspend fun bitmap(context: Context, spec: String): ImageBitmap? {
        memory[spec]?.let { return it }
        val img = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = when {
                    spec.startsWith("file:") -> File(spec.removePrefix("file:")).readBytes()
                    spec.startsWith("img:") -> {
                        val path = spec.removePrefix("img:")
                        val cache = File(context.cacheDir, "avatars/" + path.replace('/', '_'))
                        if (cache.exists()) cache.readBytes()
                        else {
                            val conn = URL(publicUrl(path)).openConnection() as HttpURLConnection
                            conn.connectTimeout = 10_000
                            conn.readTimeout = 15_000
                            val b = conn.inputStream.use { it.readBytes() }
                            cache.parentFile?.mkdirs()
                            cache.writeBytes(b)
                            b
                        }
                    }
                    else -> null
                } ?: return@runCatching null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
        if (img != null) memory[spec] = img
        return img
    }
}

/**
 * Draws an avatar [spec] at [size], or [fallback] while a photo loads or when there is none.
 * The shape is a rounded square, matching the family avatars.
 */
@Composable
fun AvatarPicture(spec: String, size: Dp, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    val preset = Avatars.preset(spec)
    val shape = RoundedCornerShape(size * 0.32f)
    when {
        preset != null -> Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = modifier.size(size).clip(shape).background(Brush.verticalGradient(listOf(preset.top, preset.bottom))),
        ) {
            Image(
                painterResource(preset.pose.res), preset.pose.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size * 1.04f),
            )
        }
        spec.startsWith("img:") || spec.startsWith("file:") -> {
            val context = LocalContext.current
            var bmp by remember(spec) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(spec) { bmp = Avatars.bitmap(context, spec) }
            val b = bmp
            if (b == null) fallback()
            else Image(b, "头像", contentScale = ContentScale.Crop, modifier = modifier.size(size).clip(shape))
        }
        else -> fallback()
    }
}
