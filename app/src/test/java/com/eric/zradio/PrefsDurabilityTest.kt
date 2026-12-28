package com.eric.zradio

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.InterProcessCoordinator
import androidx.datastore.core.ReadScope
import androidx.datastore.core.Storage
import androidx.datastore.core.StorageConnection
import androidx.datastore.core.WriteScope
import androidx.datastore.core.createSingleProcessCoordinator
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import okio.buffer
import okio.sink
import okio.source
import androidx.datastore.preferences.core.edit
import com.eric.zradio.data.PrefsBackupStore
import com.eric.zradio.data.UserPreferences
import com.eric.zradio.model.AccentStyle
import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.ThemeMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class PrefsDurabilityTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /**
     * Cross-platform test Storage backed by real PreferencesFileSerializer + fsync + REPLACE_EXISTING.
     * Production Android uses FileStorage (POSIX atomic renameTo); Windows JVM File.renameTo fails
     * when overwriting an existing target, so tests use Files.move(REPLACE_EXISTING) while exercising
     * the exact DataStoreImpl, PreferencesFileSerializer, DataMigration, and CorruptionHandler pipeline.
     */
    private fun testFileStorage(file: File): Storage<Preferences> = object : Storage<Preferences> {
        override fun createConnection(): StorageConnection<Preferences> {
            val lock = Mutex()
            val coord: InterProcessCoordinator = createSingleProcessCoordinator(file)
            return object : StorageConnection<Preferences> {
                override val coordinator: InterProcessCoordinator = coord
                override suspend fun <R> readScope(block: suspend ReadScope<Preferences>.(Boolean) -> R): R {
                    val locked = lock.tryLock()
                    try {
                        val scope = object : ReadScope<Preferences> {
                            override suspend fun readData(): Preferences {
                                if (!file.exists()) return PreferencesSerializer.defaultValue
                                return FileInputStream(file).source().buffer().use { PreferencesSerializer.readFrom(it) }
                            }
                            override fun close() {}
                        }
                        return scope.block(locked)
                    } finally {
                        if (locked) lock.unlock()
                    }
                }
                override suspend fun writeScope(block: suspend WriteScope<Preferences>.() -> Unit) {
                    lock.withLock {
                        val tmpFile = File(file.parentFile, "${file.name}.tmp")
                        val scope = object : WriteScope<Preferences> {
                            override suspend fun readData(): Preferences {
                                if (!file.exists()) return PreferencesSerializer.defaultValue
                                return FileInputStream(file).source().buffer().use { PreferencesSerializer.readFrom(it) }
                            }
                            override suspend fun writeData(value: Preferences) {
                                FileOutputStream(tmpFile).use { fos ->
                                    val sink = fos.sink().buffer()
                                    PreferencesSerializer.writeTo(value, sink)
                                    sink.flush()
                                    fos.fd.sync()
                                }
                                Files.move(tmpFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                            }
                            override fun close() {}
                        }
                        scope.block()
                    }
                }
                override fun close() {}
            }
        }
    }

    private fun openStore(pbFile: File, backupFile: File, scope: CoroutineScope): DataStore<Preferences> {
        return PreferenceDataStoreFactory.create(
            storage = testFileStorage(pbFile),
            corruptionHandler = PrefsBackupStore.createCorruptionHandler(
                backupFile = backupFile,
                initializedKey = UserPreferences.Keys.INITIALIZED,
                onLog = {}
            ),
            migrations = listOf(
                PrefsBackupStore.createRecoveryMigration(
                    backupFile = backupFile,
                    initializedKey = UserPreferences.Keys.INITIALIZED,
                    onLog = {}
                )
            ),
            scope = scope
        )
    }

    @Test
    fun recoversFavoritesAndSettingsAfterZeroByteTruncationOnReboot() = runBlocking {
        val dir = tmp.newFolder("trunc")
        val pb = File(dir, "zradio2_prefs.preferences_pb")
        val backup = File(dir, "zradio2_prefs_backup.json")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = UserPreferences.forTesting(openStore(pb, backup, scope1), backup)
            prefs.toggleFavorite(101)
            prefs.toggleFavorite(202)
            prefs.setThemeMode(ThemeMode.LIGHT)
            prefs.setAccentStyle(AccentStyle.GLACIER_CYAN)
            prefs.setCarModeOption(CarModeOption.ON)
            prefs.setAutoResumeOnStart(true)
            assertTrue(pb.length() > 0L)
            assertTrue(backup.length() > 0L)
        } finally {
            scope1.cancel()
        }

        // Simulate power-loss truncation: primary file exists on disk as 0 bytes after reboot.
        pb.writeBytes(ByteArray(0))
        assertEquals(0L, pb.length())

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val reopened = UserPreferences.forTesting(openStore(pb, backup, scope2), backup)
            val snap = reopened.snapshotFlow.first()
            assertEquals(listOf(202, 101), snap.favorites)
            assertEquals(ThemeMode.LIGHT, snap.themeMode)
            assertEquals(AccentStyle.GLACIER_CYAN, snap.accentStyle)
            assertEquals(CarModeOption.ON, snap.carModeOption)
            assertTrue(snap.autoResumeOnStart)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun recoversFavoritesAndSettingsAfterCorruptedPrimaryFile() = runBlocking {
        val dir = tmp.newFolder("corrupt")
        val pb = File(dir, "zradio2_prefs.preferences_pb")
        val backup = File(dir, "zradio2_prefs_backup.json")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = UserPreferences.forTesting(openStore(pb, backup, scope1), backup)
            prefs.setFavoritesOrder(listOf(7, 8, 9))
            prefs.setDynEqOffsetDb(-3f)
        } finally {
            scope1.cancel()
        }

        // Simulate corrupted zeroed blocks triggering CorruptionException.
        pb.writeBytes(ByteArray(64) { 0x00 })

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val reopened = UserPreferences.forTesting(openStore(pb, backup, scope2), backup)
            val snap = reopened.snapshotFlow.first()
            assertEquals(listOf(7, 8, 9), snap.favorites)
            assertEquals(-3f, snap.dynEqOffsetDb, 0.001f)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun clearingLastFavoriteStaysEmptyAcrossRestart() = runBlocking {
        val dir = tmp.newFolder("clear")
        val pb = File(dir, "zradio2_prefs.preferences_pb")
        val backup = File(dir, "zradio2_prefs_backup.json")

        val scope1 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val prefs = UserPreferences.forTesting(openStore(pb, backup, scope1), backup)
            prefs.toggleFavorite(55)
            prefs.toggleFavorite(55) // User explicitly unfavorited the last item
            assertEquals(emptyList<Int>(), prefs.snapshotFlow.first().favorites)
        } finally {
            scope1.cancel()
        }

        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val reopened = UserPreferences.forTesting(openStore(pb, backup, scope2), backup)
            assertEquals(emptyList<Int>(), reopened.snapshotFlow.first().favorites)
        } finally {
            scope2.cancel()
        }
    }

    @Test
    fun legacyPreUpgradeDataGetsMirroredOnFirstLaunchWithoutUserEdit() = runBlocking {
        val dir = tmp.newFolder("legacy")
        val pb = File(dir, "zradio2_prefs.preferences_pb")
        val backup = File(dir, "zradio2_prefs_backup.json")

        // Write legacy prefs WITHOUT _prefs_initialized and WITHOUT backup file.
        val legacyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val legacyStore = PreferenceDataStoreFactory.create(storage = testFileStorage(pb), scope = legacyScope)
            legacyStore.edit { it[UserPreferences.Keys.FAVORITES] = "[12,34]" }
        } finally {
            legacyScope.cancel()
        }
        assertTrue(!backup.exists())

        // First launch after upgrade should seal & create backup even without editing anything.
        val scope2 = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val upgraded = UserPreferences.forTesting(openStore(pb, backup, scope2), backup)
            assertEquals(listOf(12, 34), upgraded.snapshotFlow.first().favorites)
            assertTrue(backup.isFile && backup.length() > 2L)
        } finally {
            scope2.cancel()
        }
    }
}
