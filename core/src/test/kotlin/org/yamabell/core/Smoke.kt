package org.yamabell.core
import kotlin.math.sin
import kotlin.random.Random
fun main() {
    check(transition(RunState.STOPPED,Command.RESUME)==RunState.STOPPED)
    check(transition(RunState.RUNNING,Command.PAUSE)==RunState.PAUSED)
    check(transition(RunState.PAUSED,Command.STOP)==RunState.STOPPED)
    check(transition(RunState.RUNNING,Command.INTERRUPT)==RunState.INTERRUPTED)
    val c=Clapper(Random(1)); repeat(500) { check(c.step(0.0,0.0,0.0,.02)==null) }
    var count=0
    repeat(500) { if(c.step(5*sin(it*.02*2*Math.PI*1.8),0.0,0.0,.02)!=null) count++ }
    check(count in 5..87) { "walking hit count=$count" }
    repeat(100) { c.step(0.0,0.0,0.0,.02) }
    repeat(500) { check(c.step(.05*sin(it.toDouble()),0.0,0.0,.02)==null) }
    check(intervalMillis(5,false)==5000L)
    repeat(100) { check(intervalMillis(5,true) in 3750..6250) }
    val m=Melody(); check(m.nextRate()==1f); m.nextRate(); m.reset(); check(m.nextRate()==1f)
    println("PASS: state transitions; silence; synthetic walking ($count hits/10s); micro-vibration; timer bounds; melody reset")
}
