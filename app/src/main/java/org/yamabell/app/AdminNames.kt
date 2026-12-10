package org.yamabell.app

import android.content.Context
import java.io.DataInputStream
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.hypot

/** A locality is usable only when the position's uncertainty fits within a single boundary. */
internal class AdminNames(private val context: Context) {
    fun resolve(position: UserPosition): String? {
        val accuracy = position.error ?: return null
        val point = Point(position.longitude, position.latitude, accuracy + 700.0)
        return context.assets.open("geo/admin-jp.dat").use { asset ->
            DataInputStream(GZIPInputStream(asset).buffered()).use { input ->
                require(input.readInt() == 0x4A504131) // JPA1
                val prefecture = input.findArea(point) ?: return null
                input.findArea(point) ?: prefecture
            }
        }
    }

    private fun DataInputStream.findArea(point: Point): String? {
        var match: String? = null
        var overlaps = false
        repeat(readUnsignedShort()) {
            val name = ByteArray(readUnsignedByte()).also(::readFully)
            val west = readInt()
            val south = readInt()
            val east = readInt()
            val north = readInt()
            val size = readInt()
            if (point.longitude !in west / SCALE..east / SCALE || point.latitude !in south / SCALE..north / SCALE) {
                require(skipBytes(size) == size)
            } else if (fitsPolygon(point, west, south)) {
                overlaps = overlaps || match != null
                match = name.toString(Charsets.UTF_8)
            }
        }
        return match.takeUnless { overlaps }
    }

    private fun DataInputStream.fitsPolygon(point: Point, west: Int, south: Int): Boolean {
        var fits = false
        repeat(readUnsignedShort()) {
            val rings = readUnsignedShort()
            val exterior = readRing(point, west, south)
            var polygonFits = exterior.contains && exterior.edge >= point.margin
            repeat(rings - 1) {
                val hole = readRing(point, west, south)
                if (hole.contains || hole.edge < point.margin) polygonFits = false
            }
            fits = fits || polygonFits
        }
        return fits
    }

    private fun DataInputStream.readRing(point: Point, west: Int, south: Int): RingMatch {
        val size = readUnsignedShort()
        require(size >= 3)
        var longitude = west
        var latitude = south
        fun readVertex(): Vertex {
            longitude += readSignedVariable()
            latitude += readSignedVariable()
            return Vertex(
                (longitude / SCALE - point.longitude) * point.longitudeMeters,
                (latitude / SCALE - point.latitude) * METERS_PER_DEGREE,
            )
        }
        val first = readVertex()
        var previous = first
        var edge = Double.POSITIVE_INFINITY
        var contains = false
        fun edgeTo(next: Vertex) {
            if ((previous.y > 0) != (next.y > 0) &&
                previous.x - previous.y * (next.x - previous.x) / (next.y - previous.y) > 0
            ) contains = !contains
            val dx = next.x - previous.x
            val dy = next.y - previous.y
            val lengthSquared = dx * dx + dy * dy
            val offset = if (lengthSquared == 0.0) 0.0
                else (-(previous.x * dx + previous.y * dy) / lengthSquared).coerceIn(0.0, 1.0)
            edge = minOf(edge, hypot(previous.x + dx * offset, previous.y + dy * offset))
            previous = next
        }
        repeat(size - 1) { edgeTo(readVertex()) }
        edgeTo(first)
        return RingMatch(contains, edge)
    }

    private fun DataInputStream.readSignedVariable(): Int {
        var encoded = 0
        for (shift in 0..28 step 7) {
            val octet = readUnsignedByte()
            encoded = encoded or ((octet and 127) shl shift)
            if (octet < 128) return (encoded ushr 1) xor -(encoded and 1)
        }
        error("Invalid administrative index")
    }

    private data class Point(val longitude: Double, val latitude: Double, val margin: Double) {
        val longitudeMeters = METERS_PER_DEGREE * cos(Math.toRadians(latitude))
    }
    private data class Vertex(val x: Double, val y: Double)
    private data class RingMatch(val contains: Boolean, val edge: Double)

    private companion object {
        const val SCALE = 10_000.0
        const val METERS_PER_DEGREE = 110_900.0
    }
}
