package org.yamabell.app
import android.app.Activity
import android.os.*
import android.content.*
import android.graphics.Color
import android.media.MediaPlayer
import android.view.*
import android.widget.*
import org.yamabell.core.*

class MainActivity:Activity() {
    private lateinit var status:TextView; private lateinit var toggle:Button; private lateinit var current:TextView
    private var preview:MediaPlayer?=null
    private val p by lazy { Control.prefs(this) }
    private val dark get()=resources.configuration.uiMode and 0x30 == 0x20
    private val fg get()=Color.parseColor(if(dark) "#EEE9DA" else "#203C32")
    private val receiver=object:BroadcastReceiver(){ override fun onReceive(c:Context,i:Intent){ refresh() } }
    private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
    private fun label(s:String,size:Float=16f)=TextView(this).apply { text=s;textSize=size;setTextColor(fg);gravity=Gravity.CENTER;setPadding(dp(8),dp(6),dp(8),dp(6)) }
    private fun button(text:String,click:()->Unit)=Button(this).apply { this.text=text;isAllCaps=false;minHeight=dp(48);setOnClickListener{click()} }
    override fun onCreate(b:Bundle?) {
        super.onCreate(b)
        window.statusBarColor=Color.parseColor("#203C32"); window.navigationBarColor=window.statusBarColor
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(22),dp(20),dp(22),dp(24)); setBackgroundColor(Color.parseColor(if(dark) "#172C25" else "#F4F0E5")) }
        val scroll=ScrollView(this).apply { addView(root);isFillViewport=true }; setContentView(scroll)
        root.addView(label("YamaBell",30f));status=label("",20f);root.addView(status)
        val image=ImageButton(this).apply { setImageResource(R.drawable.bell);setBackgroundColor(Color.TRANSPARENT);scaleType=android.widget.ImageView.ScaleType.FIT_CENTER;contentDescription=getString(R.string.preview);setOnClickListener { preview?.release(); preview=MediaPlayer.create(this@MainActivity,Control.toneIds[Control.tone(this@MainActivity)])?.apply { setVolume(.65f,.65f);setOnCompletionListener { it.release();preview=null };start() };animate().rotation(8f).setDuration(100).withEndAction { animate().rotation(0f).setDuration(150).start() }.start() } }
        root.addView(image,LinearLayout.LayoutParams(-1,dp(180)));root.addView(label(getString(R.string.preview),13f))
        current=label("",19f);root.addView(current)
        val controls=LinearLayout(this);toggle=button(""){ Control.send(this,Control.TOGGLE) };controls.addView(toggle,LinearLayout.LayoutParams(0,-2,1f));controls.addView(button(getString(R.string.stop)){Control.send(this,Control.STOP)},LinearLayout.LayoutParams(0,-2,1f));root.addView(controls)
        val modes=LinearLayout(this); for((i,n) in listOf(R.string.motion,R.string.timer,R.string.melody).withIndex()) modes.addView(button(getString(n)){ p.edit().putInt("mode",i).apply();Control.send(this,Control.APPLY);refresh() },LinearLayout.LayoutParams(0,-2,1f));root.addView(modes)
        root.addView(label(getString(R.string.tone)));val spinner=Spinner(this);spinner.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,Control.toneNames.map{getString(it)});spinner.setSelection(Control.tone(this)); spinner.onItemSelectedListener=object:android.widget.AdapterView.OnItemSelectedListener {override fun onNothingSelected(a:AdapterView<*>?){};override fun onItemSelected(a:AdapterView<*>?,v:View?,i:Int,id:Long){if(i!=Control.tone(this@MainActivity)){p.edit().putInt("tone",i).apply();Control.send(this@MainActivity,Control.APPLY);refresh()}}};root.addView(spinner)
        fun seek(key:String, title:Int,max:Int,default:Int,min:Int=0){val name=label("${getString(title)}: ${p.getInt(key,default)}");root.addView(name);val bar=SeekBar(this).apply { this.max=max-min;progress=p.getInt(key,default)-min };bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onStartTrackingTouch(s:SeekBar){};override fun onProgressChanged(s:SeekBar,value:Int,user:Boolean){name.text="${getString(title)}: ${value+min}";if(user)p.edit().putInt(key,value+min).apply()};override fun onStopTrackingTouch(s:SeekBar){Control.send(this@MainActivity,Control.APPLY)}});root.addView(bar)}
        seek("volume",R.string.volume,100,70);seek("interval",R.string.interval,60,5,1)
        val sensitivity=Spinner(this);sensitivity.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,listOf(R.string.low,R.string.medium,R.string.high).map{getString(it)});sensitivity.setSelection(p.getInt("sensitivity",1));sensitivity.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onNothingSelected(a:AdapterView<*>?){};override fun onItemSelected(a:AdapterView<*>?,v:View?,i:Int,id:Long){if(i!=p.getInt("sensitivity",1)){p.edit().putInt("sensitivity",i).apply();Control.send(this@MainActivity,Control.APPLY)}}};root.addView(label(getString(R.string.sensitivity)));root.addView(sensitivity)
        root.addView(CheckBox(this).apply {text=getString(R.string.jitter);setTextColor(fg);isChecked=p.getBoolean("jitter",true);setOnCheckedChangeListener{_,checked->p.edit().putBoolean("jitter",checked).apply();Control.send(this@MainActivity,Control.APPLY)}})
        root.addView(label(getString(R.string.data_pending),14f));root.addView(label(getString(R.string.headphones),12f));root.addView(label(getString(R.string.notice),12f));refresh()
        if(intent.getBooleanExtra("start_from_tile",false)&&!Control.live){intent.removeExtra("start_from_tile");root.post{Control.send(this,Control.TOGGLE)}}
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED && !p.getBoolean("asked_notification",false)){p.edit().putBoolean("asked_notification",true).apply();requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),42)}
    }
    private fun refresh(){status.text=Control.stateName(this);toggle.text=Control.toggleName(this);current.text="${Control.modeName(this)} · ${getString(Control.toneNames[Control.tone(this)])}"}
    override fun onStart(){super.onStart(); if(Build.VERSION.SDK_INT>=33)registerReceiver(receiver,IntentFilter(Control.ACTION),Context.RECEIVER_NOT_EXPORTED) else { @Suppress("DEPRECATION") registerReceiver(receiver,IntentFilter(Control.ACTION)) };refresh()}
    override fun onStop(){unregisterReceiver(receiver);preview?.release();preview=null;super.onStop()}
}
