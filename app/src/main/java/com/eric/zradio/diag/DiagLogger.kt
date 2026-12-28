package com.eric.zradio.diag

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.eric.zradio.BuildConfig
import com.eric.zradio.model.PlaybackSnapshot
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Always-on, non-blocking structured diagnostic logger with rotating file persistence
 * and one-tap export to Download/ZRadio/ for real-device troubleshooting.
 */
object DiagLogger {

    private const val RING_MAX = 1500
    private const val MAX_FILE_BYTES = 512 * 1024L

    private val lock = Any()
    private val ring = ArrayDeque<String>(RING_MAX)
    private val ioExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "zradio2-diag").apply { isDaemon = true }
    }
    private val tsFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val fullFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    private val fileFmt = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US)

    private var initialized = false
    @Volatile private var logDir: File? = null
    private var logFile: File? = null
    private var writer: BufferedWriter? = null
    private var writtenBytes: Long = 0L

    private fun openWriterOnIo(file: File): BufferedWriter {
        runCatching { writer?.close() }
        writtenBytes = if (file.exists()) file.length() else 0L
        return BufferedWriter(OutputStreamWriter(FileOutputStream(file, true), Charsets.UTF_8), 4096).also {
            writer = it
        }
    }

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized) return
            val app = context.applicationContext
            ioExec.execute {
                runCatching {
                    val dir = app.getExternalFilesDir("logs") ?: File(app.filesDir, "logs")
                    dir.mkdirs()
                    logDir = dir
                    val file = File(dir, "zradio2-${fileTimestamp()}.log")
                    logFile = file
                    openWriterOnIo(file)
                    rotateOldFiles(dir)
                }
            }
            initialized = true
        }
        log("INIT", "版本 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) on ${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    fun log(tag: String, message: String) {
        val stamp = synchronized(tsFmt) { tsFmt.format(Date()) }
        val line = "$stamp [$tag] ${redactDiagnostic(message)}"
        synchronized(lock) {
            if (ring.size >= RING_MAX) ring.removeFirst()
            ring.addLast(line)
            if (!initialized) return
            ioExec.execute {
                runCatching {
                    val dir = logDir ?: return@runCatching
                    var file = logFile ?: return@runCatching
                    var w = writer ?: openWriterOnIo(file)
                    if (writtenBytes > MAX_FILE_BYTES) {
                        val next = File(dir, "zradio2-${fileTimestamp()}.log")
                        logFile = next
                        file = next
                        w = openWriterOnIo(file)
                        rotateOldFiles(dir)
                    }
                    w.write(line)
                    w.newLine()
                    w.flush()
                    writtenBytes += line.length + 1L
                }
            }
        }
    }

    private fun fileTimestamp(): String = synchronized(fileFmt) { fileFmt.format(Date()) }

    fun recentText(limit: Int = 200): String = synchronized(lock) {
        ring.toList().takeLast(limit).joinToString("\n")
    }

    fun buildReport(context: Context, snapshot: PlaybackSnapshot): String = buildString {
        appendLine("========== ZRadio 诊断报告 ==========")
        appendLine("导出时间: ${synchronized(fullFmt) { fullFmt.format(Date()) }}")
        appendLine("版本: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · 包名: ${context.packageName}")
        appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("网络: ${networkSummary(context)}")
        val st = snapshot.station
        if (st != null) {
            appendLine("当前电台: ${st.name} (id=${st.id}) · 状态=${snapshot.status}")
            appendLine("当前线路: ${snapshot.route.lineIndex + 1}/${snapshot.route.lineCount} [${snapshot.route.protocol.badge}/${snapshot.route.clusterLabel}]")
            appendLine("延迟: ${snapshot.route.latencyMs ?: -1}ms · 缓冲: ${snapshot.route.bufferedMs}ms · 响度增益: ${"%.1f".format(snapshot.totalGainDb)}dB")
            st.lines.forEachIndexed { idx, l ->
                appendLine("  线路${idx + 1}: [${l.protocol.badge}/${l.clusterId}]")
            }
        }
        appendLine("\n---------- 运行事件日志 ----------")
        synchronized(lock) {
            for (line in ring) appendLine(line)
        }
    }

    data class ExportResult(val file: File, val displayPath: String)

    fun exportReport(context: Context, snapshot: PlaybackSnapshot): ExportResult {
        val body = redactDiagnostic(buildReport(context, snapshot))
        val fileName = "zradio2-diag-${fileTimestamp()}.txt"
        val dir = logDir ?: File(context.filesDir, "logs").apply { mkdirs() }
        val privateCopy = File(dir, fileName)
        privateCopy.writeText(body, Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= 29) {
            runCatching {
                val cv = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ZRadio")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
                if (uri != null) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                    return ExportResult(privateCopy, "Download/ZRadio/$fileName")
                }
            }
        }
        return ExportResult(privateCopy, privateCopy.absolutePath)
    }

    private fun networkSummary(context: Context): String = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "?"
        val active = cm.activeNetwork ?: return "无网络"
        val caps = cm.getNetworkCapabilities(active) ?: return "?"
        val transports = mutableListOf<String>()
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) transports.add("WiFi")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) transports.add("蜂窝网络")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) transports.add("以太网")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) transports.add("VPN")
        if (transports.isEmpty()) "其它" else transports.joinToString("+")
    }.getOrDefault("?")

    private fun rotateOldFiles(dir: File?) {
        val files = dir?.listFiles()?.sortedByDescending { it.lastModified() } ?: return
        files.drop(4).forEach { runCatching { it.delete() } }
    }
}
