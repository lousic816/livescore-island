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
  // Canonical ESPN state. Resolve terminal and non-play states first, then
  // distinguish the first-half break from resumed second-half play by period.
  const completed=ty.completed===true||st.completed===true||ev.status?.type?.completed===true||
   state==='post'||nm.includes('final')||nm.includes('full_time')||nm.includes('full time')||
   nm.includes('after_extra_time')||nm.includes('after_penalties')||nm==='status_final';
  const status=completed?'finished':
   nm.includes('postpon')?'postponed':nm.includes('cancel')?'cancelled':nm.includes('delay')?'delayed':
   state==='pre'?'not_started':
   (nm.includes('halftime')||nm.includes('half-time')||nm==='ht')&&period<2?'halftime':
   state==='in'?'in_progress':
   (nm.includes('halftime')||nm.includes('half-time')||nm==='ht')?'halftime':'not_started';
  // Keep ESPN's own human-readable clock/status ahead of the raw displayClock.
  // displayClock is often only 45:00/90:00 and does not contain stoppage time.
  const espnDetail=s(ty.shortDetail||ty.detail||ty.description||'');
  const detail=status==='in_progress'?(espnDetail||clock||'LIVE'):status==='halftime'?'HALF-TIME':status==='finished'?'FT':s(ty.shortDetail||ty.detail||ty.description||(status==='postponed'?'POSTPONED':'Scheduled'));
  const lg=ev.league||root.leagues?.find?.(x=>s(x.abbreviation)===s(ev.league?.abbreviation))||{};
  // ESPN's all-soccer scoreboard often omits event.league. Its event UID
  // still carries the competition slug (for example ~l:eng.1~).
  const uidLeague=s(ev.uid).match(/~l:([^~]+)/)?.[1]||'';
  const code=s(lg.abbreviation||uidLeague||'all');
  out.push({provider:'ESPN',espn_id:s(ev.id),sport_event:{id:`espn:${s(ev.id)}`,start_time:s(ev.date),sport_event_context:{competition:{id:`espn:${code}`,name:s(lg.name||'ESPN SOCCER'),logo:s(lg.logo||lg.logos?.[0]?.href)}},competitors:[{qualifier:'home',name:s(h.team?.displayName||h.team?.name||'Home'),id:s(h.team?.id),logo:s(h.team?.logo||h.team?.logos?.[0]?.href)},{qualifier:'away',name:s(a.team?.displayName||a.team?.name||'Away'),id:s(a.team?.id),logo:s(a.team?.logo||a.team?.logos?.[0]?.href)}]},sport_event_status:{status,match_status:status,home_score:Number(h.score||0),away_score:Number(a.score||0),clock:{played:clock},period,detail,description:s(ty.description),short_detail:s(ty.shortDetail),status_name:s(ty.name),status_state:state,completed:ty.completed===true||st.completed===true},_espn:{league:code,id:s(ev.id),date:s(ev.date)}});
 }
 return out;
}
function competitions(root){const m=new Map();for(const l of root.leagues||[]){const id=s(l.abbreviation||l.id);if(id)m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}for(const e of root.events||[]){const l=e.league||{},id=s(l.abbreviation);if(id&&!m.has(id))m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}return [...m.values()].sort((a,b)=>a.name.localeCompare(b.name));}
module.exports=async({req,res,log,error})=>{
 const p=req.query||{},feed=s(p.feed||'daily').toLowerCase(),date=s(p.date||new Date().toISOString().slice(0,10)).replace(/-/g,''),league=s(p.league||'all').toLowerCase(),key=`${feed}:${date}:${p.matchId||''}:${league}`,old=cache.get(key);if(old&&Date.now()-old.at<5000)return res.json(old.value);
 try{
  if(['daily','live','competitions'].includes(feed)){const root=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=${encodeURIComponent(date)}&limit=500`),summaries=normalize(root),value=feed==='competitions'?{ok:true,provider:'ESPN',feed,data:{competitions:competitions(root)}}:{ok:true,provider:'ESPN',feed,generatedAt:new Date().toISOString(),data:{summaries,providers:{espn:true},count:summaries.length}};cache.set(key,{at:Date.now(),value});return res.json(value);}
  if(feed==='match'){
   const id=s(p.matchId).replace(/^espn:/,'');
   if(!/^\d+$/.test(id))return res.json({ok:false,error:'A valid ESPN match ID is required.'},400);
   const slugs=[league,'all'].filter((v,i,a)=>v&&a.indexOf(v)===i);
   let d=null,lastError=null;
   for(const slug of slugs){try{d=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(slug)}/summary?event=${encodeURIComponent(id)}`);if(d&&(d.plays||d.keyEvents||d.scoringPlays||d.commentary))break;}catch(e){lastError=e;}}
   if(!d)throw lastError||new Error('ESPN match summary unavailable');
   const comp=d.header?.competitions?.[0]||d.competitions?.[0]||{};
   const es=comp.status||d.header?.status||{};
   const typ=es.type||{};
   const period=Number(es.period||0);
   const state=s(typ.state||'').toLowerCase();
   const label=s(typ.name||typ.description||typ.detail||'').toLowerCase();
   const completed=typ.completed===true||es.completed===true||state==='post'||
     label.includes('final')||label.includes('full time')||label.includes('full_time');
   const matchStatus=completed?'finished':
     (label.includes('halftime')||label.includes('half-time')||label==='ht')&&period<2?'halftime':
     state==='in'?'in_progress':
     state==='pre'?'not_started':
     (label.includes('halftime')||label.includes('half-time')||label==='ht')?'halftime':'unknown';
   const matchDetail=matchStatus==='finished'?'FT':matchStatus==='halftime'?'HALF-TIME':
     s(typ.shortDetail||typ.detail||typ.description||es.displayClock||'');
   const teams=comp.competitors||[];
   const home=teams.find(x=>x.homeAway==='home')||teams[0]||{};
   const away=teams.find(x=>x.homeAway==='away')||teams[1]||{};
   const match={id,status:matchStatus,detail:matchDetail,period,clock:s(es.displayClock||es.clock?.displayValue||''),
     home_score:Number(home.score??0),away_score:Number(away.score??0),completed,
     status_name:s(typ.name),status_state:state,start_time:s(comp.date||'')};
   const collections=[d.plays,d.keyEvents,d.scoringPlays,d.commentary?.items,d.commentary].filter(Array.isArray);
   const seen=new Set(),timeline=[];
   for(const rows of collections)for(const [i,x] of rows.entries()){
    if(!x||typeof x!=='object')continue;
    const type=typeof x.type==='string'?x.type:(x.type?.text||x.type?.name||x.type?.abbreviation||'EVENT');
    const comment=s(x.text||x.shortText||x.description||x.headline||x.commentary||'');
    const time=s(x.clock?.displayValue||x.clock?.value||x.time?.displayValue||x.period?.displayName||'');
    if(!comment)continue;
    const key=s(x.id||'')+'|'+time+'|'+comment;
    if(seen.has(key))continue;seen.add(key);
    timeline.push({id:s(x.id||timeline.length),type,comment,match_time:time});
   }
   return res.json({ok:true,provider:'ESPN',feed,data:{match,timeline}});
  }
  return res.json({ok:false,error:'Unknown feed.'},400);
 }catch(e){error(`ESPN feed ${feed} failed: ${e.message}`);return res.json({ok:false,provider:'ESPN',error:'ESPN football data is temporarily unavailable.',upstreamStatus:e.message},502);}
};