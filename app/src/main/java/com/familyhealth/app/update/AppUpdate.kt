package com.familyhealth.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.familyhealth.app.cloud.CloudConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A version published by the release workflow (table app_releases). */
data class Release(
    val code: Int,
    val name: String,
    /** What is new in this and any skipped versions, newest first, one point per line. */
    val notes: List<String>,
    val url: String,
    val size: Long,
    val sha256: String,
)

/**
 * In-app updates without an app store: ask the server for the newest version, download the
 * APK inside the app with progress, check it, then hand it to the system installer. The
 * system's own "安装" confirmation cannot be skipped for apps from outside a store.
 *
 * Needs only REQUEST_INSTALL_PACKAGES, which Android grants per app the first time
 * someone allows "安装未知应用" for 豚豚; no runtime permission dialog.
 */
object AppUpdate {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Ready(val release: Release, val file: File) : State
        data class Failed(val release: Release?, val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    /** Shows the 「豚豚有新版本啦」 card; the settings page checks without popping it up. */
    private val _prompt = MutableStateFlow(false)
    val prompt: StateFlow<Boolean> = _prompt

    private val scope = CoroutineScope(Dispatchers.IO)
    private var download: Job? = null

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    private const val PREFS = "app_update"
    private const val CHECK_EVERY = 6 * 3600_000L
    private const val SNOOZE = 20 * 3600_000L

    fun installedCode(context: Context): Long = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
    }.getOrDefault(0L)

    fun installedName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    /**
     * On opening the app: check at most every few hours, and pop the card unless the person
     * tapped 「稍后再说」 for this version less than a day ago.
     */
    fun checkOnLaunch(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        fun snoozed(r: Release) = r.code == prefs.getInt("snoozed_code", 0) && now - prefs.getLong("snoozed_at", 0) < SNOOZE
        // Checked a little while ago: no network call, just bring back a card that is not snoozed.
        if (now - prefs.getLong("checked", 0) < CHECK_EVERY) {
            (_state.value as? State.Available)?.release?.let { if (!snoozed(it)) _prompt.value = true }
            return
        }
        scope.launch {
            val found = check(context) ?: return@launch
            if (!snoozed(found)) _prompt.value = true
        }
    }

    /** From settings: check now and open the card when there is something new. */
    fun checkNow(context: Context) {
        if (_state.value is State.Downloading) { _prompt.value = true; return }
        scope.launch { if (check(context) != null) _prompt.value = true }
    }

    fun showCard() { _prompt.value = true }

    /** 「稍后再说」: hide the card; ask again tomorrow. A running download carries on. */
    fun later(context: Context) {
        _prompt.value = false
        val r = (state.value as? State.Available)?.release ?: return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("snoozed_code", r.code).putLong("snoozed_at", System.currentTimeMillis()).apply()
    }

    fun dismiss() { _prompt.value = false }

    private suspend fun check(context: Context): Release? = withContext(Dispatchers.IO) {
        if (_state.value is State.Downloading || _state.value is State.Ready) {
            return@withContext (_state.value as? State.Ready)?.release ?: (_state.value as State.Downloading).release
        }
        _state.value = State.Checking
        try {
            val current = installedCode(context)
            val req = Request.Builder()
                .url("${CloudConfig.URL}/rest/v1/app_releases?select=*&version_code=gt.$current&order=version_code.desc&limit=10")
                .header("apikey", CloudConfig.ANON_KEY).build()
            val body = http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
            val rows = JSONArray(body)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("checked", System.currentTimeMillis()).apply()
            if (rows.length() == 0) {
                _state.value = State.UpToDate
                return@withContext null
            }
            val newest = rows.getJSONObject(0)
            val notes = (0 until rows.length()).flatMap { i ->
                rows.getJSONObject(i).optString("notes").lines().map { it.trim().trimStart('-', '•', '*', ' ') }.filter { it.isNotEmpty() }
            }.distinct().take(8)
            val release = Release(
                code = newest.getInt("version_code"),
                name = newest.getString("version_name"),
                notes = notes,
                url = "${CloudConfig.URL}/storage/v1/object/public/app-releases/${newest.getString("apk_path")}",
                size = newest.optLong("size"),
                sha256 = newest.getString("sha256").lowercase(),
            )
            // Already downloaded earlier (for example 「稍后再说」 after the download finished).
            val file = apkFile(context, release)
            _state.value = if (file.exists() && file.length() == release.size && sha256(file) == release.sha256) State.Ready(release, file)
            else State.Available(release)
            release
        } catch (e: Exception) {
            _state.value = State.Failed(null, "没连上网络，等会儿再试试")
            null
        }
    }

    private fun apkFile(context: Context, r: Release) = File(File(context.cacheDir, "updates"), "tuntun-${r.code}.apk")

    /** Downloads the APK with progress, checks its fingerprint, then opens the installer. */
    fun download(context: Context, release: Release) {
        if (download?.isActive == true) return
        val app = context.applicationContext
        download = scope.launch {
            val dir = File(app.cacheDir, "updates").apply { mkdirs() }
            // Older downloads are no longer needed.
            dir.listFiles()?.forEach { if (it.name != "tuntun-${release.code}.apk") it.delete() }
            val file = apkFile(app, release)
            val part = File(dir, file.name + ".part")
            _state.value = State.Downloading(release, 0f)
            try {
                // Resume a download that was cut off, where the server allows it.
                val have = if (part.exists()) part.length() else 0L
                val req = Request.Builder().url(release.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
                http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
                    val append = have > 0 && r.code == 206
                    val total = if (release.size > 0) release.size else (r.body?.contentLength() ?: -1L) + (if (append) have else 0L)
                    var done = if (append) have else 0L
                    var shown = -1
                    r.body!!.byteStream().use { input ->
                        java.io.FileOutputStream(part, append).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (isActive) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                val pct = if (total > 0) (done * 100 / total).toInt() else 0
                                if (pct != shown) {
                                    shown = pct
                                    _state.value = State.Downloading(release, (done.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
                if (!isActive) return@launch
                if (sha256(part) != release.sha256) {
                    part.delete()
                    throw IllegalStateException("安装包没下载完整，再试一次吧")
                }
                file.delete()
                part.renameTo(file)
                _state.value = State.Ready(release, file)
                _prompt.value = true
                install(app, file)
            } catch (e: IllegalStateException) {
                _state.value = State.Failed(release, e.message ?: "下载出错了")
            } catch (e: Exception) {
                _state.value = State.Failed(release, "网络断了，点「继续下载」接着下")
            }
        }
    }

    fun cancel() {
        download?.cancel()
        (state.value as? State.Downloading)?.let { _state.value = State.Available(it.release) }
    }

    /** True when Android lets 豚豚 hand an APK to the installer (Android 8+ asks once per app). */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens the page where the person allows 豚豚 to install apps. */
    fun openInstallPermission(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Hands the APK to the system installer, which asks the person to confirm. */
    fun install(context: Context, file: File) {
        if (!canInstall(context)) return
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Removes the downloaded APK once the new version runs. */
    fun cleanUp(context: Context) {
        scope.launch {
            val current = installedCode(context)
            File(context.cacheDir, "updates").listFiles()?.forEach { f ->
                val code = f.name.removePrefix("tuntun-").substringBefore(".apk").toLongOrNull()
                if (code == null || code <= current) f.delete()
            }
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** For the screenshot run: show the card with a sample release. */
    fun demo(stage: String) {
        val r = Release(
            code = 999, name = "0.1.99",
            notes = listOf("每日打卡可以长按拖动，排成你习惯的顺序", "豚豚有新版本时会在这里告诉你，点一下就能更新", "修好了几个小问题，用起来更顺手"),
            url = "", size = 12_600_000, sha256 = "",
        )
        _state.value = when (stage) {
            "downloading" -> State.Downloading(r, 0.62f)
            "ready" -> State.Ready(r, File("/dev/null"))
            "failed" -> State.Failed(r, "网络断了，点「继续下载」接着下")
            else -> State.Available(r)
        }
        _prompt.value = true
    }
}
