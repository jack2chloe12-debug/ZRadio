package com.eric.zradio.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.AccentStyle
import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.ProgramList
import com.eric.zradio.model.ProgramSchedule
import com.eric.zradio.model.ScheduleLanes
import com.eric.zradio.model.Station
import com.eric.zradio.model.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class UserPrefsSnapshot(
    val favorites: List<Int> = emptyList(),
    val history: List<Int> = emptyList(),
    val blocked: Set<Int> = emptySet(),
    val lastStationId: Int = 0,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentStyle: AccentStyle = AccentStyle.FROST_INDIGO,
    val carModeOption: CarModeOption = CarModeOption.AUTO,
    val dynEqEnabled: Boolean = true,
    val dynEqOffsetDb: Float = 0f,
    val focusRegrabInCar: Boolean = true,
    val cycleFavoritesOnly: Boolean = false,
    val autoResumeOnStart: Boolean = false,
    val keepScreenOnInCar: Boolean = true,
    val largeAudioBuffer: Boolean = true,
    val stationTrimDb: Map<Int, Float> = emptyMap(),
    val customStationsJson: String = "[]",
    val programsJson: String = "[]",
    val scheduleAutoEnabled: Boolean = false,
    val lanesJson: String = "[]",
    val activeLaneId: Int = 1
) {
    fun programSchedule(): ProgramSchedule = ProgramSchedule.fromStored(programsJson, lanesJson, activeLaneId, scheduleAutoEnabled)
}

/**
 * Pure list-reorder operations (unit-tested) so drag-and-drop and explicit buttons
 * share exact deterministic behavior.
 */
object FavoritesReorder {

    fun move(list: List<Int>, fromIndex: Int, toIndex: Int): List<Int> {
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) return list
        val mutable = list.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return mutable
    }

    fun moveById(list: List<Int>, stationId: Int, delta: Int): List<Int> {
        val idx = list.indexOf(stationId)
        if (idx < 0) return list
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        return move(list, idx, target)
    }

    fun pinToTop(list: List<Int>, stationId: Int): List<Int> {
        val idx = list.indexOf(stationId)
        if (idx <= 0) return list
        return move(list, idx, 0)
    }

    fun resolveQueue(
        allStations: List<Station>,
        visibleStations: List<Station>,
        favorites: List<Int>,
        cycleFavoritesOnly: Boolean,
        inFavoritesTab: Boolean
    ): List<Station> {
        if (favorites.isNotEmpty() && (cycleFavoritesOnly || inFavoritesTab)) {
            val byId = allStations.associateBy { it.id }
            val orderedFavs = favorites.mapNotNull { byId[it] }
            if (orderedFavs.isNotEmpty()) return orderedFavs
        }
        return visibleStations.ifEmpty { allStations }
    }
}

class UserPreferences private constructor(
    private val dataStore: DataStore<Preferences>,
    private val backupFile: File
) {

    constructor(context: Context) : this(
        dataStore = getOrCreateDataStore(context.applicationContext),
        backupFile = backupFileFor(context.applicationContext)
    )

    internal object Keys {
        val INITIALIZED = booleanPreferencesKey("_prefs_initialized")
        val FAVORITES = stringPreferencesKey("favorites_json")
        val HISTORY = stringPreferencesKey("history_json")
        val BLOCKED = stringPreferencesKey("blocked_csv")
        val LAST_STATION_ID = intPreferencesKey("last_station_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACCENT_STYLE = stringPreferencesKey("accent_style")
        val CAR_MODE = stringPreferencesKey("car_mode")
        val DYN_EQ = booleanPreferencesKey("dyn_eq_enabled")
        val DYN_EQ_OFFSET = floatPreferencesKey("dyn_eq_offset_db")
        val FOCUS_REGRAB = booleanPreferencesKey("focus_regrab_car")
        val CYCLE_FAVORITES_ONLY = booleanPreferencesKey("cycle_favorites_only")
        val AUTO_RESUME_ON_START = booleanPreferencesKey("auto_resume_on_start")
        val KEEP_SCREEN_ON_IN_CAR = booleanPreferencesKey("keep_screen_on_car")
        val LARGE_AUDIO_BUFFER = booleanPreferencesKey("large_audio_buffer")
        val STATION_TRIM_JSON = stringPreferencesKey("station_trim_json")
        val CUSTOM_STATIONS = stringPreferencesKey("custom_stations_json")
        val PROGRAMS = stringPreferencesKey("programs_json")
        val SCHEDULE_AUTO = booleanPreferencesKey("schedule_auto_enabled")
        val LANES = stringPreferencesKey("schedule_lanes_json")
        val ACTIVE_LANE = intPreferencesKey("schedule_active_lane")
        val GAIN_MEMORY = stringPreferencesKey("gain_memory_json")
    }

    val snapshotFlow: Flow<UserPrefsSnapshot> = dataStore.data.map { p ->
        UserPrefsSnapshot(
            favorites = parseIntList(p[Keys.FAVORITES]),
            history = parseIntList(p[Keys.HISTORY]).take(MAX_RECENT_STATIONS),
            blocked = parseIntSet(p[Keys.BLOCKED]),
            lastStationId = p[Keys.LAST_STATION_ID] ?: 0,
            themeMode = runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: "DARK") }.getOrDefault(ThemeMode.DARK),
            accentStyle = runCatching { AccentStyle.valueOf(p[Keys.ACCENT_STYLE] ?: "FROST_INDIGO") }.getOrDefault(AccentStyle.FROST_INDIGO),
            carModeOption = runCatching { CarModeOption.valueOf(p[Keys.CAR_MODE] ?: "AUTO") }.getOrDefault(CarModeOption.AUTO),
            dynEqEnabled = p[Keys.DYN_EQ] ?: true,
            dynEqOffsetDb = p[Keys.DYN_EQ_OFFSET] ?: 0f,
            focusRegrabInCar = p[Keys.FOCUS_REGRAB] ?: true,
            cycleFavoritesOnly = p[Keys.CYCLE_FAVORITES_ONLY] ?: false,
            autoResumeOnStart = p[Keys.AUTO_RESUME_ON_START] ?: false,
            keepScreenOnInCar = p[Keys.KEEP_SCREEN_ON_IN_CAR] ?: true,
            largeAudioBuffer = p[Keys.LARGE_AUDIO_BUFFER] ?: true,
            stationTrimDb = parseFloatMap(p[Keys.STATION_TRIM_JSON]),
            customStationsJson = p[Keys.CUSTOM_STATIONS] ?: "[]",
            programsJson = p[Keys.PROGRAMS] ?: "[]",
            scheduleAutoEnabled = p[Keys.SCHEDULE_AUTO] ?: false,
            lanesJson = p[Keys.LANES] ?: "[]",
            activeLaneId = p[Keys.ACTIVE_LANE] ?: 1
        )
    }

    private suspend fun editAndMirror(transform: (MutablePreferences) -> Unit) {
        val updated = dataStore.edit { p ->
            transform(p)
            p[Keys.INITIALIZED] = true
        }
        withContext(Dispatchers.IO) {
            PrefsBackupStore.writeAtomic(backupFile, updated)
        }
    }

    suspend fun toggleFavorite(stationId: Int) {
        editAndMirror { p ->
            val list = parseIntList(p[Keys.FAVORITES]).toMutableList()
            if (list.contains(stationId)) list.remove(stationId) else list.add(0, stationId)
            p[Keys.FAVORITES] = encodeIntList(list)
        }
    }

    suspend fun setFavoritesOrder(orderedIds: List<Int>) {
        val unique = orderedIds.distinct()
        editAndMirror { p ->
            p[Keys.FAVORITES] = encodeIntList(unique)
        }
    }

    suspend fun moveFavoriteById(stationId: Int, delta: Int) {
        editAndMirror { p ->
            val cur = parseIntList(p[Keys.FAVORITES])
            p[Keys.FAVORITES] = encodeIntList(FavoritesReorder.moveById(cur, stationId, delta))
        }
    }

    suspend fun pinFavoriteToTop(stationId: Int) {
        editAndMirror { p ->
            val cur = parseIntList(p[Keys.FAVORITES])
            p[Keys.FAVORITES] = encodeIntList(FavoritesReorder.pinToTop(cur, stationId))
        }
    }

    suspend fun pushHistory(stationId: Int) {
        editAndMirror { p ->
            val list = parseIntList(p[Keys.HISTORY]).toMutableList()
            list.remove(stationId)
            list.add(0, stationId)
            while (list.size > MAX_RECENT_STATIONS) list.removeAt(list.lastIndex)
            p[Keys.HISTORY] = encodeIntList(list)
            p[Keys.LAST_STATION_ID] = stationId
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        editAndMirror { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAccentStyle(style: AccentStyle) {
        editAndMirror { it[Keys.ACCENT_STYLE] = style.name }
    }

    suspend fun setCarModeOption(option: CarModeOption) {
        editAndMirror { it[Keys.CAR_MODE] = option.name }
    }

    suspend fun setDynEq(enabled: Boolean) {
        editAndMirror { it[Keys.DYN_EQ] = enabled }
    }

    suspend fun setDynEqOffsetDb(db: Float) {
        editAndMirror { it[Keys.DYN_EQ_OFFSET] = db.coerceIn(-12f, 6f) }
    }

    suspend fun setCycleFavoritesOnly(enabled: Boolean) {
        editAndMirror { it[Keys.CYCLE_FAVORITES_ONLY] = enabled }
    }

    suspend fun setAutoResumeOnStart(enabled: Boolean) {
        editAndMirror { it[Keys.AUTO_RESUME_ON_START] = enabled }
    }

    suspend fun setKeepScreenOnInCar(enabled: Boolean) {
        editAndMirror { it[Keys.KEEP_SCREEN_ON_IN_CAR] = enabled }
    }

    suspend fun setLargeAudioBuffer(enabled: Boolean) {
        editAndMirror { it[Keys.LARGE_AUDIO_BUFFER] = enabled }
    }

    suspend fun setStationTrimDb(stationId: Int, trimDb: Float) {
        editAndMirror { p ->
            val map = parseFloatMap(p[Keys.STATION_TRIM_JSON]).toMutableMap()
            val clamped = trimDb.coerceIn(-6f, 6f)
            if (clamped == 0f) map.remove(stationId) else map[stationId] = clamped
            p[Keys.STATION_TRIM_JSON] = encodeFloatMap(map)
        }
    }

    suspend fun setFocusRegrabInCar(enabled: Boolean) {
        editAndMirror { it[Keys.FOCUS_REGRAB] = enabled }
    }

    suspend fun blockStation(id: Int) {
        editAndMirror { p ->
            val s = parseIntSet(p[Keys.BLOCKED]).toMutableSet()
            s.add(id)
            p[Keys.BLOCKED] = s.joinToString(",")
        }
    }

    suspend fun unblockAll() {
        editAndMirror { it[Keys.BLOCKED] = "" }
    }

    suspend fun addCustomStation(name: String, url: String, frequency: String, category: String): Station {
        var created: Station? = null
        editAndMirror { p ->
            val arr = runCatching { JSONArray(p[Keys.CUSTOM_STATIONS] ?: "[]") }.getOrElse { JSONArray() }
            var maxId = 900000
            for (i in 0 until arr.length()) {
                val id = arr.optJSONObject(i)?.optInt("i", 0) ?: 0
                if (id > maxId) maxId = id
            }
            val nextId = maxId + 1
            val lines = CdnClusterClassifier.cleanAndPrioritize(listOf(url))
            val obj = JSONObject().apply {
                put("i", nextId)
                put("n", name.trim())
                put("g", "自定义电台")
                put("r", "中国大陆")
                put("c", category.ifBlank { "综合" })
                put("f", frequency.trim())
                put("co", lines.firstOrNull()?.protocol?.badge ?: "LIVE")
                put("l", JSONArray().apply { put(url.trim()) })
            }
            arr.put(obj)
            p[Keys.CUSTOM_STATIONS] = arr.toString()
            created = Station(
                id = nextId,
                name = name.trim(),
                group = "自定义电台",
                region = "中国大陆",
                category = category.ifBlank { "综合" },
                frequency = frequency.trim(),
                codec = lines.firstOrNull()?.protocol?.badge ?: "LIVE",
                lines = lines,
                isCustom = true
            )
        }
        return created!!
    }

    suspend fun removeCustomStation(id: Int) {
        editAndMirror { p ->
            val arr = runCatching { JSONArray(p[Keys.CUSTOM_STATIONS] ?: "[]") }.getOrElse { JSONArray() }
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optInt("i", 0) != id) out.put(o)
            }
            p[Keys.CUSTOM_STATIONS] = out.toString()
        }
    }

    suspend fun editSchedule(transform: (ProgramSchedule) -> ProgramSchedule) {
        editAndMirror { values ->
            val current = ProgramSchedule.fromStored(
                programs = values[Keys.PROGRAMS] ?: "[]",
                lanes = values[Keys.LANES] ?: "[]",
                activeLaneId = values[Keys.ACTIVE_LANE] ?: 1,
                enabled = values[Keys.SCHEDULE_AUTO] ?: false
            )
            val next = transform(current)
            if (next.programs != current.programs) values[Keys.PROGRAMS] = ProgramList.toJson(next.programs)
            if (next.lanes != current.lanes) values[Keys.LANES] = ScheduleLanes.toJson(next.lanes)
            if (next.activeLaneId != current.activeLaneId) values[Keys.ACTIVE_LANE] = next.activeLaneId
            if (next.enabled != current.enabled) values[Keys.SCHEDULE_AUTO] = next.enabled
        }
    }

    suspend fun getStoredGainDb(stationId: Int): Float? {
        val raw = dataStore.data.first()[Keys.GAIN_MEMORY] ?: return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val key = "id$stationId"
        return if (obj.has(key)) obj.optDouble(key).toFloat() else null
    }

    suspend fun storeGainDb(stationId: Int, gainDb: Float) {
        editAndMirror { p ->
            val obj = runCatching { JSONObject(p[Keys.GAIN_MEMORY] ?: "{}") }.getOrElse { JSONObject() }
            obj.put("id$stationId", gainDb.toDouble())
            p[Keys.GAIN_MEMORY] = obj.toString()
        }
    }

    private fun parseIntList(json: String?): List<Int> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val a = JSONArray(json)
            List(a.length()) { a.getInt(it) }
        }.getOrDefault(emptyList())
    }

    private fun encodeIntList(list: List<Int>): String =
        JSONArray().apply { list.forEach { put(it) } }.toString()

    private fun parseIntSet(csv: String?): Set<Int> {
        if (csv.isNullOrBlank()) return emptySet()
        return csv.split(",").mapNotNull { it.trim().toIntOrNull() }.toSet()
    }

    private fun parseFloatMap(json: String?): Map<Int, Float> {
        if (json.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val out = mutableMapOf<Int, Float>()
            val it = obj.keys()
            while (it.hasNext()) {
                val k = it.next()
                k.toIntOrNull()?.let { id -> out[id] = obj.optDouble(k, 0.0).toFloat() }
            }
            out
        }.getOrDefault(emptyMap())
    }

    private fun encodeFloatMap(map: Map<Int, Float>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.toString(), v.toDouble()) }
        return obj.toString()
    }

    companion object {
        const val MAX_RECENT_STATIONS = 15
        private const val DATASTORE_NAME = "zradio2_prefs"
        private const val BACKUP_FILE_NAME = "zradio2_prefs_backup.json"

        private val storeLock = Any()
        @Volatile private var cachedStore: DataStore<Preferences>? = null

        private fun backupFileFor(appContext: Context): File =
            File(appContext.filesDir, BACKUP_FILE_NAME)

        private fun getOrCreateDataStore(appContext: Context): DataStore<Preferences> {
            cachedStore?.let { return it }
            return synchronized(storeLock) {
                cachedStore?.let { return@synchronized it }
                val backup = backupFileFor(appContext)
                val created = PreferenceDataStoreFactory.create(
                    corruptionHandler = PrefsBackupStore.createCorruptionHandler(
                        backupFile = backup,
                        initializedKey = Keys.INITIALIZED,
                        onLog = { DiagLogger.log("PREFS", it) }
                    ),
                    migrations = listOf(
                        PrefsBackupStore.createRecoveryMigration(
                            backupFile = backup,
                            initializedKey = Keys.INITIALIZED,
                            onLog = { DiagLogger.log("PREFS", it) }
                        )
                    ),
                    produceFile = { appContext.preferencesDataStoreFile(DATASTORE_NAME) }
                )
                cachedStore = created
                created
            }
        }

        internal fun forTesting(dataStore: DataStore<Preferences>, backupFile: File): UserPreferences =
            UserPreferences(dataStore, backupFile)
    }
}
