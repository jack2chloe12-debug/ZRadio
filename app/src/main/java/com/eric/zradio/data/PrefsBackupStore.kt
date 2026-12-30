package com.eric.zradio.data

import android.system.Os
import android.system.OsConstants
import androidx.datastore.core.DataMigration
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Crash- and power-loss-safe JSON mirror for Preferences DataStore.
 * Writes to a sibling .tmp file, calls FileDescriptor.sync() before closing, atomically renames,
 * and fsyncs the parent directory when supported so head-unit hard reboots cannot wipe favorites
 * or settings even if the primary preferences_pb file is truncated to 0 bytes or corrupted.
 */
object PrefsBackupStore {

    private val ioLock = Any()

    fun encode(prefs: Preferences): String {
        val root = JSONObject()
        for ((key, value) in prefs.asMap()) {
            val entry = JSONObject()
            when (value) {
                is String -> {
                    entry.put("t", "s")
                    entry.put("v", value)
                }
                is Int -> {
                    entry.put("t", "i")
                    entry.put("v", value)
                }
                is Boolean -> {
                    entry.put("t", "b")
                    entry.put("v", value)
                }
                is Float -> {
                    entry.put("t", "f")
                    entry.put("v", value.toDouble())
                }
                is Long -> {
                    entry.put("t", "l")
                    entry.put("v", value)
                }
                is Double -> {
                    entry.put("t", "d")
                    entry.put("v", value)
                }
                is Set<*> -> {
                    val arr = JSONArray()
                    value.filterIsInstance<String>().forEach { arr.put(it) }
                    entry.put("t", "ss")
                    entry.put("v", arr)
                }
                else -> continue
            }
            root.put(key.name, entry)
        }
        return root.toString()
    }

    fun decode(json: String): Preferences? {
        if (json.isBlank()) return null
        return runCatching {
            val root = JSONObject(json)
            val out = mutablePreferencesOf()
            val keys = root.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val entry = root.optJSONObject(name) ?: continue
                when (entry.optString("t")) {
                    "s" -> out[stringPreferencesKey(name)] = entry.optString("v", "")
                    "i" -> out[intPreferencesKey(name)] = entry.optInt("v")
                    "b" -> out[booleanPreferencesKey(name)] = entry.optBoolean("v")
                    "f" -> out[floatPreferencesKey(name)] = entry.optDouble("v").toFloat()
                    "l" -> out[longPreferencesKey(name)] = entry.optLong("v")
                    "d" -> out[doublePreferencesKey(name)] = entry.optDouble("v")
                    "ss" -> {
                        val arr = entry.optJSONArray("v") ?: JSONArray()
                        val set = LinkedHashSet<String>(arr.length())
                        for (i in 0 until arr.length()) {
                            set.add(arr.optString(i, ""))
                        }
                        out[stringSetPreferencesKey(name)] = set
                    }
                }
            }
            if (out.asMap().isEmpty()) null else out.toPreferences()
        }.getOrNull()
    }

    fun writeAtomic(file: File, prefs: Preferences): Boolean = synchronized(ioLock) {
        runCatching {
            val parent = file.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val bytes = encode(prefs).toByteArray(Charsets.UTF_8)
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            if (!tmp.renameTo(file)) {
                // Fallback for filesystems where renameTo does not overwrite an existing target.
                if (file.exists()) file.delete()
                if (!tmp.renameTo(file)) {
                    tmp.copyTo(file, overwrite = true)
                    tmp.delete()
                }
            }
            if (parent != null) syncDirectoryQuietly(parent)
            true
        }.getOrDefault(false)
    }

    fun read(file: File): Preferences? = synchronized(ioLock) {
        if (!file.isFile || file.length() <= 2L) return@synchronized null
        runCatching { decode(file.readText(Charsets.UTF_8)) }.getOrNull()
    }

    fun createRecoveryMigration(
        backupFile: File,
        initializedKey: Preferences.Key<Boolean>,
        onLog: (String) -> Unit
    ): DataMigration<Preferences> = object : DataMigration<Preferences> {

        override suspend fun shouldMigrate(currentData: Preferences): Boolean {
            val empty = currentData.asMap().isEmpty()
            if (empty && backupFile.isFile && backupFile.length() > 2L) return true
            if (!empty && currentData[initializedKey] != true) return true
            return false
        }

        override suspend fun migrate(currentData: Preferences): Preferences {
            if (currentData.asMap().isEmpty()) {
                val restored = read(backupFile)
                if (restored != null) {
                    val mutable = restored.toMutablePreferences()
                    mutable[initializedKey] = true
                    val result = mutable.toPreferences()
                    onLog("restored ${result.asMap().size} keys from backup after empty/truncated primary")
                    return result
                }
                return currentData
            }
            // Upgrade path from older versions: seal sentinel & persist first backup immediately.
            val mutable = currentData.toMutablePreferences()
            mutable[initializedKey] = true
            val sealed = mutable.toPreferences()
            writeAtomic(backupFile, sealed)
            onLog("sealed ${sealed.asMap().size} existing keys and created backup mirror")
            return sealed
        }

        override suspend fun cleanUp() {
            // Keep backup mirror intact across restarts.
        }
    }

    fun createCorruptionHandler(
        backupFile: File,
        initializedKey: Preferences.Key<Boolean>,
        onLog: (String) -> Unit
    ): ReplaceFileCorruptionHandler<Preferences> = ReplaceFileCorruptionHandler { ex ->
        val restored = read(backupFile)
        if (restored != null) {
            val mutable = restored.toMutablePreferences()
            mutable[initializedKey] = true
            val result = mutable.toPreferences()
            onLog("recovered ${result.asMap().size} keys from backup after CorruptionException: ${ex.message}")
            result
        } else {
            onLog("DataStore CorruptionException with no valid backup: ${ex.message}")
            emptyPreferences()
        }
    }

    private fun syncDirectoryQuietly(dir: File) {
        // POSIX fd fsync works on API 21+; android.system.Os avoids the API 26 java.nio.file path APIs.
        runCatching {
            val fd = Os.open(dir.absolutePath, OsConstants.O_RDONLY, 0)
            try { Os.fsync(fd) } finally { Os.close(fd) }
        }
    }
}
