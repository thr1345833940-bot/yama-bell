package org.yamabell.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.location.Location
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.yamabell.core.DistanceMatch
import org.yamabell.core.distanceMatch

internal enum class HistoryWindow { WEEK, MONTH, YEAR, FIVE, TEN, ALL }

internal data class Area(val code: String, val parent: String?, val title: String)
internal data class UserPosition(val latitude: Double, val longitude: Double, val error: Float?, val recordedAt: Long)
internal data class Report(
    val id: String, val date: String, val event: String, val eventCode: String, val injury: Boolean,
    val place: String, val description: String?, val source: String, val organization: String,
    val url: String, val sourceFile: String?, val spatial: DistanceMatch?, val summary: String?,
    val originalPlace: String?, val originalDate: String?, val originalEvent: String?,
    val timestamp: String?, val endDate: String?,
)
internal data class BearSource(
    val title: String, val organization: String, val attribution: String?, val url: String,
    val license: String?, val licenseUrl: String?, val termsUrl: String?,
)
internal data class PackDetails(val version: String, val integratedAt: Instant?, val releasedAt: Instant?)
internal data class HistoryResult(
    val version: String, val releasedAt: Instant?, val coverageThrough: String?,
    val count: Int, val reports: List<Report>, val coverage: String, val coverageNotes: List<String>,
    val meshCount: Int, val sources: List<BearSource>, val alertsAvailable: Boolean,
)

internal sealed interface UpdateStep {
    data class Available(val version: String) : UpdateStep
    data class Downloading(val version: String, val bytes: Long, val total: Long) : UpdateStep
    data class Verifying(val version: String) : UpdateStep
}

internal class BearStore(
    private val context: Context,
    private val openAsset: ((URI) -> InputStream?)? = null,
) {
    private val dir = File(context.filesDir, "bear")
    private val pointer = AtomicFile(File(dir, "active.json"))
    private val bundled by lazy { parse(context.assets.open("bear/manifest.json").use { it.readBytes() }) }

    suspend fun details(): PackDetails = io {
        active().let { PackDetails(it.version, it.integratedAt, it.releasedAt) }
    }

    suspend fun areas(locale: String): List<Area> = io {
        database(active()).use { db ->
            val labels = labels(db, "region", locale)
            db.rawQuery("SELECT code,parent_code,name_raw FROM regions WHERE code <> 'JP' ORDER BY code", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(Area(cursor.getString(0), cursor.getString(1), labels[cursor.getString(0)] ?: cursor.getString(2)))
                    }
                }
            }
        }
    }

    suspend fun query(
        area: String?, position: UserPosition?, radiusKm: Int, window: HistoryWindow, locale: String,
    ): HistoryResult = io {
        require(area != null || position != null)
        val pack = active()
        val end = LocalDate.now(ZoneId.of("Asia/Tokyo"))
        val start = when (window) {
            HistoryWindow.WEEK -> end.minusDays(6).toString()
            HistoryWindow.MONTH -> end.minusDays(29).toString()
            HistoryWindow.YEAR -> end.minusYears(1).plusDays(1).toString()
            HistoryWindow.FIVE -> end.minusYears(5).plusDays(1).toString()
            HistoryWindow.TEN -> end.minusYears(10).plusDays(1).toString()
            HistoryWindow.ALL -> "0001-01-01"
        }
        database(pack).use { db ->
            val eventLabels = labels(db, "event_type", locale)
            val sourceLabels = labels(db, "source", locale)
            val coverageLabels = labels(db, "coverage", locale)
            val reports = reports(db, area, position, radiusKm, start, end.toString(), eventLabels, sourceLabels)
            val region = area.takeIf { position == null }
            val ranges = coverage(db, region, start, end.toString(), coverageLabels)
            val coveredThrough = coverage(db, region, "0001-01-01", end.toString(), coverageLabels)
                .filterNot { it.status == "gap" }.maxOfOrNull { it.endsOn }
            val sources = sources(db, sourceLabels)
            val coverage = when {
                region == null -> "unknown"
                ranges.none { it.status != "gap" } -> "none"
                else -> "partial"
            }
            HistoryResult(
                version = pack.version,
                releasedAt = pack.releasedAt,
                coverageThrough = coveredThrough,
                count = reports.first,
                reports = reports.second,
                coverage = coverage,
                coverageNotes = ranges.map { it.note }.distinct(),
                meshCount = meshes(db, area, position),
                sources = sources,
                alertsAvailable = (pack.document.optJSONObject("counts")?.optInt("alerts") ?: 0) > 0,
            )
        }
    }

    suspend fun update(onProgress: (UpdateStep) -> Unit = {}): String? = UPDATE_LOCK.withLock {
        val current = io { active() }
        withContext(Dispatchers.IO) {
            val newer = try {
                fetchManifest("manifest-mobile.json")
            } catch (_: MissingAsset) {
                fetchManifest("manifest.json")
            }
            if (newer.sequence == current.sequence) {
                require(newer.version == current.version) { "Release sequence reused" }
                if (newer.sqlite.sha256 == current.sqlite.sha256 ||
                    (current.gzip != null && newer.gzip == null)
                ) return@withContext null
                require(current.schema == 2 && current.gzip == null && newer.gzip != null) { "Release sequence reused" }
            } else {
                require(newer.sequence > current.sequence && newer.isNewerThan(current)) { "Older release" }
            }
            val asset = newer.gzip ?: newer.sqlite
            coroutineContext.ensureActive()
            onProgress(UpdateStep.Available(newer.version))
            var lastPercent = -1L
            fun progress(bytes: Long) {
                coroutineContext.ensureActive()
                val percent = bytes * 100 / asset.size
                if (percent != lastPercent) {
                    lastPercent = percent
                    onProgress(UpdateStep.Downloading(newer.version, bytes, asset.size))
                }
            }
            val verifying = { onProgress(UpdateStep.Verifying(newer.version)) }
            download(URI.create("$RELEASE_BASE/download/v${newer.version}/${asset.name}")) { input ->
                progress(0)
                if (newer.gzip == null) {
                    stage(newer, input, ::progress, verifying)
                } else {
                    val compressed = File.createTempFile("incoming-", ".gz", dir)
                    try {
                        writeVerified(asset, input, compressed, ::progress, verifying)
                        GZIPInputStream(compressed.inputStream(), 32768).use { unpacked ->
                            stage(newer, unpacked, { coroutineContext.ensureActive() })
                        }
                    } finally {
                        compressed.delete()
                    }
                }
            }
            coroutineContext.ensureActive()
            synchronized(LOCK) {
                val output = pointer.startWrite()
                try {
                    output.write(newer.bytes)
                    pointer.finishWrite(output)
                } catch (e: Exception) {
                    pointer.failWrite(output)
                    throw e
                }
                if (current.sqlite.sha256 != bundled.sqlite.sha256 && current.sqlite.sha256 != newer.sqlite.sha256) {
                    file(current).delete()
                }
            }
            newer.version
        }
    }

    private fun fetchManifest(name: String): Pack =
        download(URI.create("$RELEASE_BASE/latest/download/$name")) { parse(readManifest(it)) }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        synchronized(LOCK) { dir.mkdirs(); block() }
    }

    private fun active(): Pack {
        val cached = runCatching { parse(pointer.readFully()) }.getOrNull()
        if (cached != null && cached.sequence >= bundled.sequence && file(cached).length() == cached.sqlite.size) {
            if (runCatching { database(cached).close() }.isSuccess) return cached
        }
        if (file(bundled).length() != bundled.sqlite.size ||
            runCatching { database(bundled).close() }.isFailure) {
            context.assets.open("bear/${bundled.sqlite.name}").use { stage(bundled, it) }
        }
        return bundled
    }

    private fun stage(pack: Pack, input: InputStream, progress: (Long) -> Unit = {}, verifying: () -> Unit = {}) {
        val temp = File.createTempFile("incoming-", ".sqlite", dir)
        try {
            writeVerified(pack.sqlite, input, temp, progress, verifying)
            database(pack, temp).use { db ->
                db.rawQuery("PRAGMA quick_check", null).use { cursor ->
                    require(cursor.moveToFirst() && cursor.getString(0) == "ok") { "Damaged SQLite" }
                }
                db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'", null).use { cursor ->
                    val tables = buildSet { while (cursor.moveToNext()) add(cursor.getString(0)) }
                    require(tables.containsAll(setOf("metadata", "activities", "coverage", "sources", "regions", "habitat", "translations", "alerts")))
                }
            }
            require(temp.renameTo(file(pack))) { "Package install failed" }
        } finally {
            temp.delete()
        }
    }

    private fun writeVerified(asset: Asset, input: InputStream, file: File, progress: (Long) -> Unit, verifying: () -> Unit) {
        val hash = MessageDigest.getInstance("SHA-256")
        var total = 0L
        file.outputStream().use { out ->
            val buffer = ByteArray(32768)
            while (true) {
                val length = input.read(buffer)
                if (length < 0) break
                total += length
                require(total <= asset.size) { "Oversized file" }
                hash.update(buffer, 0, length)
                out.write(buffer, 0, length)
                progress(total)
            }
            verifying()
            val checksum = hash.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            require(total == asset.size && checksum == asset.sha256) { "Incorrect checksum" }
            out.fd.sync()
        }
    }

    private fun database(pack: Pack, path: File = file(pack)): SQLiteDatabase {
        val db = SQLiteDatabase.openDatabase(path.path, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
        try {
            db.rawQuery("PRAGMA application_id", null).use { require(it.moveToFirst() && it.getInt(0) == 0x4A424431) }
            db.rawQuery("PRAGMA user_version", null).use { require(it.moveToFirst() && it.getInt(0) == pack.schema) }
            db.rawQuery("SELECT key, value FROM metadata", null).use { cursor ->
                val metadata = buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
                require(metadata["scope_id"] == "jp" && metadata["release_version"] == pack.version
                    && metadata["release_sequence"] == pack.sequence.toString() && metadata["schema_version"] == pack.schema.toString())
                if (pack.gzip != null) require(metadata["distribution"] == "mobile_snapshot")
            }
            return db
        } catch (e: Exception) {
            db.close()
            throw e
        }
    }

    private fun reports(
        db: SQLiteDatabase, area: String?, position: UserPosition?, radius: Int, start: String, end: String,
        eventLabels: Map<String, String>, sourceLabels: Map<String, String>,
    ): Pair<Int, List<Report>> {
        val condition = when {
            position != null -> "AND a.latitude IS NOT NULL AND a.longitude IS NOT NULL"
            area?.length == 2 -> "AND a.prefecture_code = ?"
            else -> "AND a.municipality_code = ?"
        }
        val args = if (position != null) arrayOf(start, end) else arrayOf(start, end, requireNotNull(area))
        val results = mutableListOf<Report>()
        val distances = FloatArray(1)
        var count = 0
        db.rawQuery(
            """SELECT a.id,a.event_type,a.latitude,a.longitude,a.uncertainty_m,a.record_json,s.id,s.title_raw,s.url,s.organization_raw
               FROM activities a JOIN sources s ON s.id=a.source_id
               WHERE a.status='active' AND a.date_end >= ? AND a.date_start <= ? $condition
               ORDER BY a.date_start DESC, a.id""", args,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val spatial = if (position != null) {
                    Location.distanceBetween(position.latitude, position.longitude, cursor.getDouble(2), cursor.getDouble(3), distances)
                    distanceMatch(distances[0].toDouble(), position.error, cursor.getInt(4).takeUnless { cursor.isNull(4) },
                        radius * 1000) ?: continue
                } else null
                count++
                if (results.size >= 30) continue
                val record = JSONObject(cursor.getString(5))
                val location = record.getJSONObject("location")
                val original = record.optJSONObject("original")
                val event = cursor.getString(1)
                val whenRecorded = record.getJSONObject("when")
                val timestamp = whenRecorded.getString("value")
                results.add(Report(
                    id = cursor.getString(0), date = timestamp.substringBefore('T'), event = eventLabels[event] ?: event,
                    eventCode = event, injury = event == "human_injury" || record.textOrNull("human_injury") == "yes",
                    place = location.textOrNull("name_normalized") ?: original?.textOrNull("municipality").orEmpty(),
                    description = original?.textOrNull("description"), source = sourceLabels[cursor.getString(6)] ?: cursor.getString(7),
                    organization = cursor.getString(9), url = cursor.getString(8), sourceFile = record.textOrNull("source_url"),
                    spatial = spatial, summary = record.textOrNull("summary"),
                    originalPlace = listOfNotNull(
                        original?.textOrNull("municipality"), original?.textOrNull("place") ?: location.textOrNull("name_raw"),
                    ).distinct().joinToString(" ").takeIf(String::isNotBlank),
                    originalDate = listOfNotNull(original?.textOrNull("date"), original?.textOrNull("time"))
                        .joinToString(" ").takeIf(String::isNotBlank),
                    originalEvent = original?.textOrNull("event_type"),
                    timestamp = timestamp.takeIf { 'T' in it }, endDate = whenRecorded.textOrNull("end"),
                ))
            }
        }
        return count to results
    }

    private data class CoverageRange(val status: String, val endsOn: String, val note: String)

    private fun coverage(db: SQLiteDatabase, area: String?, start: String, end: String, labels: Map<String, String>): List<CoverageRange> {
        if (area == null) return emptyList()
        return db.rawQuery("""SELECT id,status,ends_on,note FROM coverage
            WHERE layer IN ('recent','history') AND starts_on <= ? AND ends_on >= ?
            AND (region_code = ? OR region_code = ? OR (length(?) = 2 AND substr(region_code,1,2) = ?))
            ORDER BY starts_on, id""", arrayOf(end, start, area, area.take(2), area, area)).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(CoverageRange(cursor.getString(1), cursor.getString(2),
                    labels[cursor.getString(0)] ?: cursor.getString(3)))
            }
        }
    }

    private fun meshes(db: SQLiteDatabase, area: String?, position: UserPosition?): Int {
        val statement = if (position != null) """SELECT count(*) FROM habitat WHERE observation='observed'
            AND south<=? AND north>=? AND west<=? AND east>=?""" else
            "SELECT count(*) FROM habitat WHERE observation='observed' AND region_code=?"
        val params = if (position != null) arrayOf(position.latitude.toString(), position.latitude.toString(),
            position.longitude.toString(), position.longitude.toString()) else arrayOf(requireNotNull(area))
        return db.rawQuery(statement, params).use { cursor -> if (cursor.moveToFirst()) cursor.getInt(0) else 0 }
    }

    private fun sources(db: SQLiteDatabase, titles: Map<String, String>) = db.rawQuery(
        """SELECT id,title_raw,organization_raw,attribution,url,license_id,license_url,record_json
           FROM sources WHERE reuse='allowed' ORDER BY id""", null,
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(BearSource(titles[cursor.getString(0)] ?: cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getString(4), cursor.getString(5), cursor.getString(6),
                    JSONObject(cursor.getString(7)).textOrNull("terms_url")))
            }
        }
    }

    private fun labels(db: SQLiteDatabase, kind: String, locale: String): Map<String, String> {
        val preferred = locale.lowercase(Locale.ROOT)
        return db.rawQuery("""SELECT entity_id,text FROM translations WHERE entity_type=? AND locale IN ('ja',?) AND status <> 'draft'
            ORDER BY CASE WHEN lower(locale)=? THEN 1 ELSE 0 END""", arrayOf(kind, preferred, preferred)).use { cursor ->
            buildMap { while (cursor.moveToNext()) put(cursor.getString(0), cursor.getString(1)) }
        }
    }

    private fun file(pack: Pack) = File(dir, "${pack.sqlite.sha256}.sqlite")

    private fun readManifest(input: InputStream): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val length = input.read(buffer)
            if (length < 0) return output.toByteArray()
            require(output.size() + length <= 1_048_576) { "Manifest too large" }
            output.write(buffer, 0, length)
        }
    }

    private fun parse(bytes: ByteArray): Pack {
        require(bytes.size <= 1_048_576)
        val body = JSONObject(bytes.toString(Charsets.UTF_8))
        val schema = body.getInt("schema_version")
        val distribution = body.getString("distribution")
        val mobile = distribution == "mobile_snapshot"
        require(body.getInt("manifest_version") == 1 && schema in 1..2 && body.getString("scope_id") == "jp")
        require(distribution == "snapshot" || (mobile && schema == 2))
        val assets = body.getJSONObject("assets")
        val release = body.getJSONObject("release")
        val version = release.getString("version")
        val sequence = release.getLong("sequence")
        val releasedAt = release.textOrNull("released_at")?.let { runCatching { Instant.parse(it) }.getOrNull() }
        val integratedAt = release.textOrNull("integrated_at")?.let { runCatching { Instant.parse(it) }.getOrNull() }
        require(version.matches(Regex("(?:0|[1-9][0-9]{0,8})(?:\\.(?:0|[1-9][0-9]{0,8})){2}")) && sequence > 0)
        val filename = "japan-bear-data-$version-jp" + if (mobile) "-mobile.sqlite" else ".sqlite"
        val sqlite = parseAsset(assets.getJSONObject("sqlite"), filename)
        val gzip = if (mobile) parseAsset(assets.getJSONObject("sqlite_gzip"), "$filename.gz") else null
        return Pack(bytes, body, schema, version, sequence, sqlite, gzip, releasedAt, integratedAt)
    }

    private fun parseAsset(body: JSONObject, filename: String): Asset {
        val size = body.getLong("bytes")
        val sha256 = body.getString("sha256")
        require(body.getString("file") == filename && size in 1..104_857_600 && sha256.matches(Regex("[a-f0-9]{64}")))
        return Asset(filename, size, sha256)
    }

    private fun <T> download(initial: URI, consume: (InputStream) -> T): T {
        openAsset?.let { return (it(initial) ?: throw MissingAsset()).use(consume) }
        var url = initial
        repeat(5) {
            require(url.scheme == "https" && url.host in RELEASE_HOSTS && url.userInfo == null && url.port == -1)
            val connection = url.toURL().openConnection() as HttpsURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "YamaBell Android")
            try {
                when (connection.responseCode) {
                    200 -> return connection.inputStream.use(consume)
                    301, 302, 303, 307, 308 -> url = url.resolve(requireNotNull(connection.getHeaderField("Location")))
                    404 -> throw MissingAsset()
                    else -> error("Data download returned HTTP ${connection.responseCode}")
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    private class MissingAsset : java.io.IOException("Data release asset not found")

    private data class Asset(val name: String, val size: Long, val sha256: String)

    private data class Pack(
        val bytes: ByteArray, val document: JSONObject, val schema: Int, val version: String, val sequence: Long,
        val sqlite: Asset, val gzip: Asset?, val releasedAt: Instant?, val integratedAt: Instant?,
    ) {
        fun isNewerThan(other: Pack): Boolean {
            val before = other.version.split('.').map(String::toInt)
            val after = version.split('.').map(String::toInt)
            for (i in before.indices) if (before[i] != after[i]) return after[i] > before[i]
            return false
        }
    }

    private companion object {
        val LOCK = Any()
        val UPDATE_LOCK = Mutex()
        const val RELEASE_BASE = "https://github.com/thr1345833940-bot/japan-bear-data/releases"
        val RELEASE_HOSTS = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    }
}

private fun JSONObject.textOrNull(key: String) = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
