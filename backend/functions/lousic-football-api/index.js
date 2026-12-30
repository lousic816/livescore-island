const cache = new Map();
async function jsonFetch(url) {
 let last;
 for (const host of ['site.api.espn.com','site.web.api.espn.com']) {
  try { const r=await fetch(url.replace('site.api.espn.com',host),{headers:{Accept:'application/json','User-Agent':'python-requests/2.32.3'},signal:AbortSignal.timeout(12000)}); const b=await r.text(); if(!r.ok){last=new Error(`ESPN ${host} HTTP ${r.status}`);continue;} try{return JSON.parse(b);}catch{last=new Error('ESPN invalid JSON');} } catch(e){last=e;}
 }
 throw last||new Error('ESPN unavailable');
}
const s=v=>String(v??'');
function normalize(root){
 const out=[];
 for(const ev of root.events||[]){
  const c=ev.competitions?.[0];if(!c)continue;const ts=c.competitors||[];const h=ts.find(x=>x.homeAway==='home')||ts[0],a=ts.find(x=>x.homeAway==='away')||ts[1];if(!h||!a)continue;
  const st=c.status||ev.status||{},ty=st.type||{},period=Number(st.period||0),clock=s(st.displayClock),state=s(ty.state||'').toLowerCase(),nm=s(ty.name||ty.description||ty.detail||'').toLowerCase();
  // One canonical ESPN state: terminal flags first, then non-play outcomes,
  // then the actual period. ESPN can keep a human label stale across transitions.
  const nonPlay=nm.includes('postpon')?'postponed':nm.includes('cancel')?'cancelled':
   nm.includes('suspend')?'suspended':nm.includes('abandon')?'abandoned':nm.includes('delay')?'delayed':null;
  const completed=ty.completed===true||st.completed===true||ev.status?.type?.completed===true||
   state==='post'||nm.includes('final')||nm.includes('full_time')||nm.includes('full time')||
   nm.includes('after_extra_time')||nm.includes('after_penalties')||nm==='status_final';
  const kickoff=Date.parse(s(ev.date));
  const futureKickoff=Number.isFinite(kickoff)&&kickoff>Date.now();
  const status=nonPlay|| (completed?'finished':
   futureKickoff?'not_started':
   state==='pre'?'not_started':
   (nm.includes('halftime')||nm.includes('half-time')||nm==='ht')&&period<2?'halftime':
   state==='in'?'in_progress':
   (nm.includes('halftime')||nm.includes('half-time')||nm==='ht')?'halftime':'not_started');
  const detail=status==='in_progress'?(clock||'LIVE'):status==='halftime'?'HALF-TIME':status==='finished'?'FT':s(ty.shortDetail||ty.detail||(status==='postponed'?'POSTPONED':status==='not_started'?'Scheduled':'Scheduled'));
  const lg=ev.league||root.leagues?.[0]||{},code=s(lg.abbreviation||'all');
  out.push({provider:'ESPN',espn_id:s(ev.id),sport_event:{id:`espn:${s(ev.id)}`,start_time:s(ev.date),sport_event_context:{competition:{id:`espn:${code}`,name:s(lg.name||'ESPN SOCCER'),logo:s(lg.logo||lg.logos?.[0]?.href)}},competitors:[{qualifier:'home',name:s(h.team?.displayName||h.team?.name||'Home'),id:s(h.team?.id),logo:s(h.team?.logo||h.team?.logos?.[0]?.href)},{qualifier:'away',name:s(a.team?.displayName||a.team?.name||'Away'),id:s(a.team?.id),logo:s(a.team?.logo||a.team?.logos?.[0]?.href)}]},sport_event_status:{status,match_status:status,home_score:Number(h.score||0),away_score:Number(a.score||0),clock:{played:clock},period,detail},_espn:{league:code,id:s(ev.id)}});
 }
 return out;
}
function competitions(root){const m=new Map();for(const l of root.leagues||[]){const id=s(l.abbreviation||l.id);if(id)m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}for(const e of root.events||[]){const l=e.league||{},id=s(l.abbreviation);if(id&&!m.has(id))m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}return [...m.values()].sort((a,b)=>a.name.localeCompare(b.name));}
module.exports=async({req,res,log,error})=>{
 const p=req.query||{},feed=s(p.feed||'daily').toLowerCase(),date=s(p.date||new Date().toISOString().slice(0,10)).replace(/-/g,''),league=s(p.league||'all').toLowerCase(),key=`${feed}:${date}:${p.matchId||''}:${league}`,old=cache.get(key);if(old&&Date.now()-old.at<5000)return res.json(old.value);
 try{
  if(['daily','live','competitions'].includes(feed)){const root=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=${encodeURIComponent(date)}&limit=500`),summaries=normalize(root),value=feed==='competitions'?{ok:true,provider:'ESPN',feed,data:{competitions:competitions(root)}}:{ok:true,provider:'ESPN',feed,generatedAt:new Date().toISOString(),data:{summaries,providers:{espn:true},count:summaries.length}};cache.set(key,{at:Date.now(),value});return res.json(value);}
  if(feed==='match'){const id=s(p.matchId).replace(/^espn:/,'');if(!/^\d+$/.test(id))return res.json({ok:false,error:'A valid ESPN match ID is required.'},400);const d=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(league)}/summary?event=${encodeURIComponent(id)}`),plays=d.plays||d.keyEvents||[];return res.json({ok:true,provider:'ESPN',feed,data:{timeline:plays.map((x,i)=>({id:s(x.id||i),type:x.type?.text||x.type?.name||'EVENT',comment:x.text||x.shortText||'Match event',match_time:x.clock?.displayValue||x.clock?.value||''}))}});}
  return res.json({ok:false,error:'Unknown feed.'},400);
 }catch(e){error(`ESPN feed ${feed} failed: ${e.message}`);return res.json({ok:false,provider:'ESPN',error:'ESPN football data is temporarily unavailable.',upstreamStatus:e.message},502);}
};