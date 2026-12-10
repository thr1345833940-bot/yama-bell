package org.yamabell.app

import android.content.ContextWrapper
import android.database.sqlite.SQLiteDatabase
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.zip.GZIPOutputStream
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.yamabell.core.Mode
import org.yamabell.core.RunState

@RunWith(AndroidJUnit4::class)
class IntegrationTest {

    @Test
    fun bundledOfficialSnapshotSupportsOfflineAreaQueries() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = BearStore(context)
        assertTrue(store.areas("zh-Hans").any { it.code == "19" && it.title == "山梨县" })

        val yamanashi = store.query("19", null, 5, HistoryWindow.ALL, "ja")
        assertEquals("0.1.0", yamanashi.version)
        assertEquals(Instant.parse("2026-11-30T08:57:17Z"), yamanashi.releasedAt)
        assertEquals(9, yamanashi.count)
        assertEquals(4, yamanashi.meshCount)
        assertEquals("partial", yamanashi.coverage)

        val nagaoka = store.query("15202", null, 5, HistoryWindow.ALL, "en")
        assertEquals(8, nagaoka.count)
        assertTrue(nagaoka.reports.all { it.source.contains("Nagaoka") })
        assertEquals("none", store.query("13", null, 5, HistoryWindow.ALL, "ja").coverage)
    }

    @Test
    fun installsMobileSnapshotAndKeepsItWhenAnUpdateIsCorrupt() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val target = instrumentation.targetContext
        val sandbox = createTempDirectory(target.cacheDir.toPath(), "bear-update-").toFile()
        try {
            val context = object : ContextWrapper(target) {
                override fun getFilesDir() = sandbox
            }
            val testAssets = instrumentation.context.assets
            val full = testAssets.list("bear-mobile")?.contains("manifest-mobile.json") == true
            if (InstrumentationRegistry.getArguments().getString("requireFullBearPack") == "true") {
                assertTrue("Full mobile data fixture is present", full)
            }
            val assets = if (full) {
                val manifest = JSONObject(testAssets.open("bear-mobile/manifest-mobile.json").bufferedReader().use { it.readText() })
                val gzipName = manifest.getJSONObject("assets").getJSONObject("sqlite_gzip").getString("file")
                manifest to testAssets.open("bear-mobile/$gzipName.fixture").use { it.readBytes() }
            } else {
                mobileFixture(context, sandbox)
            }
            val (manifest, compressed) = assets
            val gzipName = manifest.getJSONObject("assets").getJSONObject("sqlite_gzip").getString("file")
            var badUpdate = false
            val store = BearStore(context) { uri ->
                when (uri.path.substringAfterLast('/')) {
                    "manifest-mobile.json" -> {
                        val advertised = manifest.toString().let { if (badUpdate) it.replace("0.3.0", "0.4.0") else it }
                        JSONObject(advertised).also {
                            if (badUpdate) it.getJSONObject("release").put("sequence", 4)
                        }.toString().byteInputStream()
                    }
                    gzipName -> compressed.inputStream()
                    gzipName.replace("0.3.0", "0.4.0") -> byteArrayOf(0, 1).inputStream()
                    else -> null
                }
            }

            assertEquals("0.1.0", store.query("19", null, 5, HistoryWindow.ALL, "ja").version)
            assertEquals("0.3.0", store.update())
            val installed = store.query("19", null, 5, HistoryWindow.ALL, "ja")
            assertEquals("0.3.0", installed.version)
            assertEquals(if (full) 1638 else 9, installed.count)
            assertTrue(installed.reports.all { it.description == null })
            if (full) {
                assertEquals(23417, store.query("05", null, 5, HistoryWindow.ALL, "ja").count)
                assertEquals(166, store.query("15202", null, 5, HistoryWindow.ALL, "ja").count)
                val position = UserPosition(39.66085021, 140.5555415, 100f, 0)
                val nearby = store.query(null, position, 5, HistoryWindow.ALL, "ja")
                assertTrue(nearby.count > 0)
                assertTrue(nearby.meshCount > 0)
            }
            assertEquals(null, store.update())
            badUpdate = true
            assertEquals("Incorrect checksum", runCatching { store.update() }.exceptionOrNull()?.message)
            assertEquals(installed, store.query("19", null, 5, HistoryWindow.ALL, "ja"))
        } finally {
            sandbox.deleteRecursively()
        }
    }

    private fun mobileFixture(context: ContextWrapper, directory: File): Pair<JSONObject, ByteArray> {
        val file = File(directory, "fixture.sqlite")
        context.assets.open("bear/japan-bear-data-0.1.0-jp.sqlite").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.version = 2
            db.execSQL("UPDATE metadata SET value='2' WHERE key='schema_version'")
            db.execSQL("UPDATE metadata SET value='0.3.0' WHERE key='release_version'")
            db.execSQL("UPDATE metadata SET value='3' WHERE key='release_sequence'")
            db.execSQL("INSERT INTO metadata VALUES ('distribution', 'mobile_snapshot')")
            db.rawQuery("SELECT id, record_json FROM activities", null).use { records ->
                while (records.moveToNext()) {
                    val record = JSONObject(records.getString(1))
                    record.remove("original")
                    db.execSQL("UPDATE activities SET record_json=? WHERE id=?", arrayOf(record.toString(), records.getString(0)))
                }
            }
        }
        val raw = file.readBytes()
        val buffer = java.io.ByteArrayOutputStream()
        GZIPOutputStream(buffer).use { it.write(raw) }
        val compressed = buffer.toByteArray()
        fun asset(name: String, bytes: ByteArray) = JSONObject()
            .put("file", name)
            .put("bytes", bytes.size)
            .put("sha256", MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        val manifest = JSONObject(context.assets.open("bear/manifest.json").bufferedReader().use { it.readText() })
        val filename = "japan-bear-data-0.3.0-jp-mobile.sqlite"
        manifest.put("schema_version", 2).put("distribution", "mobile_snapshot")
        manifest.getJSONObject("release").put("version", "0.3.0").put("sequence", 3)
        manifest.put("assets", JSONObject().put("sqlite", asset(filename, raw)).put("sqlite_gzip", asset("$filename.gz", compressed)))
        return manifest to compressed
    }

    @Test
    fun timerServiceCanShareStartPauseResumeAndStop() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                Control.send(it, BellAction.STOP)
                Control.change { settings -> settings.copy(mode = Mode.TIMER, interval = 2) }
                Control.send(it, BellAction.TOGGLE)
            }
            waitFor(RunState.RUNNING)
            scenario.onActivity { Control.send(it, BellAction.TOGGLE) }
            waitFor(RunState.PAUSED)
            scenario.onActivity { Control.send(it, BellAction.TOGGLE) }
            waitFor(RunState.RUNNING)
            scenario.onActivity { Control.send(it, BellAction.STOP) }
            waitFor(RunState.STOPPED)
        }
    }

    private fun waitFor(status: RunState) {
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (Control.state.status != status && SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(100)
        }
        assertEquals(status, Control.state.status)
    }
}
