package com.livescoreisland.app
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
class MainActivity:Activity(){
 private lateinit var rows:LinearLayout
 private var selected:Match?=null
 private val leagues=listOf("eng.1","esp.1","ita.1","ger.1","fra.1","uefa.champions")
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
  val root=LinearLayout(this).apply{orientation=1;setPadding(18,24,18,20);setBackgroundColor(0xFF071426.toInt())}
  root.addView(TextView(this).apply{text="LOUSIC • LIVE SCORE ISLAND";textSize=22f;gravity=Gravity.CENTER;setTextColor(-1)})
  root.addView(Button(this).apply{text="Refresh matches";setOnClickListener{load()}})
  rows=LinearLayout(this).apply{orientation=1};root.addView(rows)
  root.addView(Button(this).apply{text="Start floating scoreboard";setOnClickListener{
   val m=selected
   if(m==null)Toast.makeText(this@MainActivity,"Select a match first",0).show()
   else if(!Settings.canDrawOverlays(this@MainActivity))startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+packageName)))
   else startForegroundService(Intent(this@MainActivity,FloatingScoreService::class.java).apply{putExtra("event",m.id);putExtra("league",m.league);putExtra("home",m.home);putExtra("away",m.away);putExtra("score",m.score);putExtra("status",m.status)})
  }})
  root.addView(Button(this).apply{text="Stop scoreboard";setOnClickListener{stopService(Intent(this@MainActivity,FloatingScoreService::class.java))}})
  setContentView(root);load()
 }
 private fun load(){rows.removeAllViews();rows.addView(TextView(this).apply{text="Loading matches…";setTextColor(-1)})
  thread{val all=mutableListOf<Match>();leagues.forEach{lg->try{
   val c=URL("https://site.api.espn.com/apis/site/v2/sports/soccer/"+lg+"/scoreboard").openConnection() as HttpURLConnection;c.connectTimeout=9000;c.readTimeout=9000
   val ev=JSONObject(c.inputStream.bufferedReader().use{it.readText()}).optJSONArray("events")
   if(ev!=null)for(i in 0 until ev.length()){val e=ev.getJSONObject(i);val cp=e.optJSONArray("competitions")?.optJSONObject(0)?:continue;val ts=cp.optJSONArray("competitors")?:continue
    var h="Home";var a="Away";var hs="0";var ascore="0"
    for(j in 0 until ts.length()){val t=ts.getJSONObject(j);val nm=t.optJSONObject("team")?.optString("displayName")?:"Team";if(t.optString("homeAway")=="home"){h=nm;hs=t.optString("score","0")}else{a=nm;ascore=t.optString("score","0")}}
    val st=cp.optJSONObject("status")?.optJSONObject("type")?.optString("shortDetail","Scheduled")?:"Scheduled";all.add(Match(e.optString("id"),lg,h,a,hs+" - "+ascore,st))
   };c.disconnect()
  }catch(_:Exception){}}
  runOnUiThread{rows.removeAllViews();if(all.isEmpty())rows.addView(TextView(this).apply{text="No matches loaded. Check connection and refresh.";setTextColor(-1)})
   all.take(50).forEach{m->rows.addView(Button(this).apply{isAllCaps=false;text=m.home+"  "+m.score+"  "+m.away+"\n"+m.status;setOnClickListener{selected=m;Toast.makeText(this@MainActivity,"Selected "+m.home+" vs "+m.away,0).show()}})}
  }}
 }
 data class Match(val id:String,val league:String,val home:String,val away:String,val score:String,val status:String)
}
