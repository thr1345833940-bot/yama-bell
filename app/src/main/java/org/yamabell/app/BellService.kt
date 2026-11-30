package org.yamabell.app

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.hardware.*
import android.media.*
import android.os.*
import org.yamabell.core.*

class BellService : Service(), SensorEventListener {
    private lateinit var pool: SoundPool
    private lateinit var sensors: SensorManager
    private val handler=Handler(Looper.getMainLooper())
    private val model=Clapper(); private val melody=Melody()
    private val soundIds=IntArray(Control.toneIds.size)
    private val ready=mutableSetOf<Int>()
    private val streams=ArrayDeque<Int>()
    private var lastNs=0L; private val gravity=DoubleArray(3); private var hasGravity=false
    private var wake: PowerManager.WakeLock?=null
    private var linear=false
    private var error=false
    private val timer=object:Runnable { override fun run() {
        if(Control.state!=RunState.RUNNING || Control.mode(this@BellService)!=Mode.TIMER) return
        play(1f,1f); scheduleTimer()
    } }
    override fun onBind(intent:Intent?)=null
    override fun onCreate() {
        super.onCreate(); Control.live=true; Control.state=RunState.STOPPED
        sensors=getSystemService(SensorManager::class.java)
        val attrs=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        pool=SoundPool.Builder().setMaxStreams(5).setAudioAttributes(attrs).build()
        pool.setOnLoadCompleteListener { _,id,status -> if(status==0) ready.add(id) else { error=true; interrupt() } }
        Control.toneIds.forEachIndexed { i,id -> soundIds[i]=pool.load(this,id,1) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("bell",getString(R.string.channel),NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val command=intent?.action ?: Control.STOP
        if(command==Control.STOP) { stopRun(); return START_NOT_STICKY }
        if(!Control.prefs(this).getBoolean("active",false) && Control.state==RunState.STOPPED && command!=Control.TOGGLE) { stopRun(); return START_NOT_STICKY }
        when(command) {
            Control.TOGGLE -> Control.state=when(Control.state) {RunState.RUNNING->RunState.PAUSED; RunState.PAUSED->RunState.RUNNING; else->RunState.RUNNING}
            Control.MODE -> Control.prefs(this).edit().putInt("mode",(Control.mode(this).ordinal+1)%3).apply()
            Control.TONE -> Control.prefs(this).edit().putInt("tone",(Control.tone(this)+1)%Control.toneIds.size).apply()
        }
        if(error) { interrupt(); return START_NOT_STICKY }
        // User-initiated media playback only; never restart from boot or a killed process.
        try { startForeground(17,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }
        catch(e:RuntimeException) { interrupt(); return START_NOT_STICKY }
        Control.prefs(this).edit().putBoolean("active",true).apply()
        configure(); Control.refresh(this)
        return START_NOT_STICKY
    }
    private fun configure() {
        handler.removeCallbacks(timer); sensors.unregisterListener(this); lastNs=0; hasGravity=false; model.reset(); melody.reset()
        streams.forEach { pool.stop(it) }; streams.clear()
        if(Control.state!=RunState.RUNNING) { releaseWake(); return }
        // A partial lock is held only while actively running; no lock in pause/stop.
        if(wake?.isHeld!=true) wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"YamaBell:active").apply { setReferenceCounted(false); acquire() }
        if(Control.mode(this)==Mode.TIMER) { scheduleTimer(); return }
        val sensor=sensors.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION) ?: sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if(sensor==null) { android.widget.Toast.makeText(this,R.string.no_sensor,android.widget.Toast.LENGTH_LONG).show(); interrupt(); return }
        linear=sensor.type==Sensor.TYPE_LINEAR_ACCELERATION
        if(!sensors.registerListener(this,sensor,25_000,handler)) interrupt()
    }
    private fun scheduleTimer() {
        val p=Control.prefs(this); handler.postDelayed(timer,intervalMillis(p.getInt("interval",5),p.getBoolean("jitter",true)))
    }
    override fun onSensorChanged(e:SensorEvent) {
        if(Control.state!=RunState.RUNNING) return
        val dt=if(lastNs==0L) .025 else (e.timestamp-lastNs)/1e9; lastNs=e.timestamp
        val a=DoubleArray(3) { e.values[it].toDouble() }
        if(!linear) { if(!hasGravity){a.copyInto(gravity);hasGravity=true;return}; val k=(dt/(.35+dt)).coerceIn(0.0,1.0); for(i in 0..2) { gravity[i]+=k*(a[i]-gravity[i]); a[i]-=gravity[i] } }
        val sensitivity=doubleArrayOf(.65,1.0,1.65)[Control.prefs(this).getInt("sensitivity",1).coerceIn(0,2)]
        val hit=model.step(a[0],a[1],a[2],dt,sensitivity) ?: return
        play(hit.intensity,if(Control.mode(this)==Mode.MELODY) melody.nextRate() else hit.pitch)
    }
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {}
    private fun play(intensity:Float,pitch:Float) {
        val id=soundIds[Control.tone(this)]; if(id !in ready) return
        val vol=Control.prefs(this).getInt("volume",70).coerceIn(0,100)/100f*intensity*.65f
        val stream=pool.play(id,vol,vol,1,0,pitch.coerceIn(.5f,2f))
        if(stream!=0) { if(streams.size>=8) streams.removeFirst(); streams.addLast(stream) }
    }
    private fun notification():Notification {
        val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,"bell").setSmallIcon(R.drawable.bell).setContentTitle(Control.stateName(this)).setContentText("${Control.modeName(this)} · ${getString(Control.toneNames[Control.tone(this)])}").setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null,Control.toggleName(this),Control.pending(this,Control.TOGGLE)).build())
            .addAction(Notification.Action.Builder(null,getString(R.string.stop),Control.pending(this,Control.STOP)).build()).build()
    }
    private fun releaseWake() { wake?.let { if(it.isHeld) it.release() }; wake=null }
    private fun interrupt() { Control.state=RunState.INTERRUPTED; Control.prefs(this).edit().putBoolean("active",true).apply(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); Control.refresh(this) }
    private fun stopRun() { Control.state=RunState.STOPPED; Control.prefs(this).edit().putBoolean("active",false).apply(); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); Control.refresh(this) }
    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null); sensors.unregisterListener(this); releaseWake(); pool.release()
        if(Control.state!=RunState.STOPPED) Control.state=RunState.INTERRUPTED
        Control.live=false; Control.refresh(this); super.onDestroy()
    }
}
