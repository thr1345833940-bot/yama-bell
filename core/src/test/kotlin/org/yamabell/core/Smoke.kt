package org.yamabell.core

import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

fun main() {
    val first = Clapper(Random(1))
    val rotated = Clapper(Random(1))
    repeat(500) { check(first.step(0.0, 0.0, 0.0, .02) == null) }
    var count = 0
    repeat(500) {
        val a = 5 * sin(it * .02 * 2 * Math.PI * 1.8)
        val hit = first.step(a, 0.0, 0.0, .02)
        val diagonal = rotated.step(a / sqrt(3.0), a / sqrt(3.0), a / sqrt(3.0), .02)
        check((hit != null) == (diagonal != null))
        if (hit != null) count++
    }
    check(count in 5..76) { "walking hit count=$count" }
    repeat(100) { first.step(0.0, 0.0, 0.0, .02) }
    repeat(500) { check(first.step(.05 * sin(it.toDouble()), 0.0, 0.0, .02) == null) }
    check(first.step(Double.NaN, 0.0, 0.0, .02) == null)
    check(intervalMillis(5, TimerStyle.FIXED) == 5000L)
    repeat(100) {
        check(intervalMillis(5, TimerStyle.JITTER) in 4000..6000)
        check(intervalMillis(5, TimerStyle.RANDOM) in 2750..7750)
    }
    val melody = Melody(Random(1))
    check(melody.nextNote(1000).rate == 1f)
    check(melody.nextNote(1500).rate > 1f)
    check(melody.nextNote(15000).rate == 1f)
    check(melody.phrase(MelodyStyle.GENERATED).last().semitones == 0)
    val exact = distanceMatch(1500.0, 25f, 30, 2000)
    check(exact?.kind == DistanceMatch.Kind.WITHIN)
    check(distanceMatch(2100.0, 200f, 30, 2000)?.kind == DistanceMatch.Kind.OVERLAPS)
    check(distanceMatch(1000.0, 300f, null, 2000) == DistanceMatch(DistanceMatch.Kind.UNBOUNDED, null))
    check(distanceMatch(3100.0, 300f, 100, 2000) == null)
    println("PASS: silence, rotated walking ($count strikes), microvibration, interval styles, melody reset, distance uncertainty")
}
