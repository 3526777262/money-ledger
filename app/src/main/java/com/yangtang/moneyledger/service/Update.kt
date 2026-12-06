package com.yangtang.moneyledger.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Base64
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** 应用内更新：查 GitHub release → 下载 APK → 覆盖安装，数据不动。 */
object Update {
    data class Info(val code: Int, val name: String, val apkUrl: String)

    private const val RELEASE_API = "https://api.github.com/repos/3526777262/money-ledger/releases/tags/latest"
    private const val VERSION_API = "https://api.github.com/repos/3526777262/money-ledger/contents/version.json"

    private val _available = MutableStateFlow<Info?>(null)
    val available: StateFlow<Info?> = _available

    /** -1 空闲；0..100 下载进度。 */
    private val _progress = MutableStateFlow(-1)
    val progress: StateFlow<Int> = _progress

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var lastCheck = 0L

    fun currentVersionName(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"

    private fun currentCode(context: Context): Long {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }

    suspend fun check(context: Context, force: Boolean = false): Info? {
        if (!force && System.currentTimeMillis() - lastCheck < 6 * 3600_000L) return _available.value
        lastCheck = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            try {
                val body = httpGet(RELEASE_API) ?: return@withContext _available.value
                val assets = JSONObject(body).getJSONArray("assets")
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.getString("name") == "money-ledger.apk") apkUrl = a.getString("browser_download_url")
                }
                if (apkUrl == null) return@withContext _available.value
                val metaBody = httpGet(VERSION_API) ?: return@withContext _available.value
                val metaJson = String(Base64.decode(JSONObject(metaBody).getString("content"), Base64.DEFAULT))
                val meta = JSONObject(metaJson)
                val info = if (meta.getInt("versionCode") > currentCode(context))
                    Info(meta.getInt("versionCode"), meta.getString("versionName"), apkUrl) else null
                _available.value = info
                info
            } catch (_: Exception) {
                _available.value
            }
        }
    }

    suspend fun download(context: Context, info: Info): File? = withContext(Dispatchers.IO) {
        _error.value = null
        _progress.value = 0
        try {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
            val out = File(dir, "money-ledger-update.apk")
            val conn = URL(info.apkUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "money-ledger-android")
            if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) _progress.value = (done * 100 / total).toInt().coerceIn(0, 100)
                    }
                }
            }
            _progress.value = 100
            out
        } catch (e: Exception) {
            _error.value = e.message ?: "网络错误"
            _progress.value = -1
            null
        }
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun httpGet(url: String): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("User-Agent", "money-ledger-android")
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        return if (conn.responseCode == 200) conn.inputStream.bufferedReader().use { it.readText() } else null
    }
}