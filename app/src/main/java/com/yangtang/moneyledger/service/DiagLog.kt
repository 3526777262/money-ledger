package com.yangtang.moneyledger.service

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DiagLog {
    private const val MAX_LINES = 200
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    @Synchronized
    fun append(context: Context, msg: String) {
        try {
            val f = File(context.filesDir, "diag.log")
            val lines = if (f.exists()) f.readLines() else emptyList()
            f.writeText((lines + "${fmt.format(Date())} $msg").takeLast(MAX_LINES).joinToString("\n"))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun read(context: Context): List<String> = try {
        val f = File(context.filesDir, "diag.log")
        if (f.exists()) f.readLines().asReversed() else emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    fun clear(context: Context) {
        try {
            File(context.filesDir, "diag.log").delete()
        } catch (_: Exception) {
        }
    }
}
