package com.livescoreisland.app
import android.app.*
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.TextView
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
class FloatingScoreService:Service(){
 private lateinit var wm:WindowManager
 private var bubble:TextView?=null
 private var event="";private var league="";private var home="";private var away="";private var score="";private var status=""
 @Volatile private var running=true
 private var expanded=false
 override fun onCreate(){super.onCreate();wm=getSystemService(WINDOW_SERVICE) as WindowManager;if(Build.VERSION.SDK_INT>=26)(getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel("scores","Live scoreboard",NotificationManager.IMPORTANCE_LOW))}
 override fun onStartCommand(i:Intent?,f:Int,s:Int):Int{
  event=i?.getStringExtra("event")?:event;league=i?.getStringExtra("league")?:league;home=i?.getStringExtra("home")?:home;away=i?.getStringExtra("away")?:away;score=i?.getStringExtra("score")?:score;status=i?.getStringExtra("status")?:status
  val b=if(Build.VERSION.SDK_INT>=26)Notification.Builder(this,"scores")else Notification.Builder(this)
  startForeground(2,b.setContentTitle("Lousic Livescore").setContentText("$home $score $away").setSmallIcon(android.R.drawable.ic_media_play).setOngoing(true).build());attach();poll();return START_NOT_STICKY
 }
 private fun attach(){if(bubble!=null){refresh();return}
  val v=TextView(this).apply{setTextColor(-1);setBackgroundColor(0xEE08264A.toInt());textSize=14f;setPadding(16,12,16,12)}
  val type=if(Build.VERSION.SDK_INT>=26)WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
  val p=WindowManager.LayoutParams(-2,-2,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT).apply{gravity=Gravity.TOP or Gravity.START;x=16;y=150}
  v.setOnTouchListener(object:View.OnTouchListener{var sx=0f;var sy=0f;var px=0;var py=0;var moved=false
   override fun onTouch(view:View,e:MotionEvent):Boolean{when(e.action){MotionEvent.ACTION_DOWN->{sx=e.rawX;sy=e.rawY;px=p.x;py=p.y;moved=false;return true}
    MotionEvent.ACTION_MOVE->{val dx=(e.rawX-sx).toInt();val dy=(e.rawY-sy).toInt();if(kotlin.math.abs(dx)+kotlin.math.abs(dy)>8)moved=true;p.x=px+dx;p.y=py+dy;wm.updateViewLayout(v,p);return true}
    MotionEvent.ACTION_UP->{if(!moved){expanded=!expanded;refresh()};return true}};return true}
  });bubble=v;wm.addView(v,p);refresh()
 }
 private fun refresh(){bubble?.text=if(expanded)"$home\n$score\n$away\n$status\nTap to minimise"else "$home  $score  $away • $status"}
 private fun poll(){thread(name="score-poller"){while(running){try{
  val c=URL("https://site.api.espn.com/apis/site/v2/sports/soccer/"+league+"/summary?event="+event).openConnection() as HttpURLConnection;c.connectTimeout=9000;c.readTimeout=9000
  val j=JSONObject(c.inputStream.bufferedReader().use{it.readText()});val cp=j.optJSONObject("header")?.optJSONArray("competitions")?.optJSONObject(0);val ts=cp?.optJSONArray("competitors")
  if(ts!=null){var h="0";var a="0";for(k in 0 until ts.length()){val t=ts.getJSONObject(k);if(t.optString("homeAway")=="home")h=t.optString("score","0")else a=t.optString("score","0")};score=h+" - "+a}
  status=cp?.optJSONObject("status")?.optJSONObject("type")?.optString("shortDetail",status)?:status;c.disconnect();android.os.Handler(mainLooper).post{refresh()}
 }catch(_:Exception){};try{Thread.sleep(20000)}catch(_:Exception){}}}}
 override fun onDestroy(){running=false;bubble?.let{try{wm.removeView(it)}catch(_:Exception){}};bubble=null;super.onDestroy()}
 override fun onBind(i:Intent?):IBinder?=null
}
