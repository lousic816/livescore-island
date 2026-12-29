const cache = new Map();
let goalTestCache = null;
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
  const st=c.status||ev.status||{},ty=st.type||{},period=Number(st.period||0),clock=s(st.displayClock),minute=Number((clock.match(/\d{1,3}/)||[])[0]||0),state=s(ty.state||'pre').toLowerCase(),nm=s(ty.name).toLowerCase();
  const resumedSecondHalf=state==='in'&&(period>=2||minute>45);
  const status=state==='in'?(nm.includes('half')&&!resumedSecondHalf?'halftime':'in_progress'):state==='post'?'finished':nm.includes('postpon')?'postponed':nm.includes('cancel')?'cancelled':nm.includes('delay')?'delayed':'not_started';
  const detail=status==='in_progress'?(clock||'LIVE'):status==='halftime'?'HALF-TIME':s(ty.shortDetail||ty.detail||(status==='finished'?'FT':status==='postponed'?'POSTPONED':'Scheduled'));
  const lg=ev.league||root.leagues?.[0]||{},code=s(lg.abbreviation||'all');
  out.push({provider:'ESPN',espn_id:s(ev.id),sport_event:{id:`espn:${s(ev.id)}`,start_time:s(ev.date),sport_event_context:{competition:{id:`espn:${code}`,name:s(lg.name||'ESPN SOCCER'),logo:s(lg.logo||lg.logos?.[0]?.href)}},competitors:[{qualifier:'home',name:s(h.team?.displayName||h.team?.name||'Home'),id:s(h.team?.id),logo:s(h.team?.logo||h.team?.logos?.[0]?.href)},{qualifier:'away',name:s(a.team?.displayName||a.team?.name||'Away'),id:s(a.team?.id),logo:s(a.team?.logo||a.team?.logos?.[0]?.href)}]},sport_event_status:{status,match_status:status,home_score:Number(h.score||0),away_score:Number(a.score||0),clock:{played:clock},period,detail},_espn:{league:code,id:s(ev.id)}});
 }
 return out;
}
function competitions(root){const m=new Map();for(const l of root.leagues||[]){const id=s(l.abbreviation||l.id);if(id)m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}for(const e of root.events||[]){const l=e.league||{},id=s(l.abbreviation);if(id&&!m.has(id))m.set(id,{id:`espn:${id}`,name:s(l.name),logo:s(l.logo||l.logos?.[0]?.href)});}return [...m.values()].sort((a,b)=>a.name.localeCompare(b.name));}
module.exports=async({req,res,log,error})=>{
 const p=req.query||{},feed=s(p.feed||'daily').toLowerCase(),date=s(p.date||new Date().toISOString().slice(0,10)).replace(/-/g,''),league=s(p.league||'all').toLowerCase(),key=`${feed}:${date}:${p.matchId||''}:${league}`,old=cache.get(key);if(old&&Date.now()-old.at<5000)return res.json(old.value);
 try{
  if(feed==='goal-test'){
   if(goalTestCache&&Date.now()-goalTestCache.at<60000)return res.json(goalTestCache.value);
   const apiKey=process.env.GOAL_API_KEY;if(!apiKey)return res.json({ok:false,provider:'GOAL API',error:'GOAL_API_KEY is not configured.'},503);
   const r=await fetch('https://api.goal-api.com/v1/fixtures/live',{headers:{Accept:'application/json',Authorization:`Bearer ${apiKey}`},signal:AbortSignal.timeout(12000)});
   const raw=await r.text();let body={};try{body=JSON.parse(raw)}catch{}
   const limits={'limit':r.headers.get('x-ratelimit-limit'),'remaining':r.headers.get('x-ratelimit-remaining'),'reset':r.headers.get('x-ratelimit-reset'),'window':r.headers.get('x-ratelimit-type')};
   if(!r.ok){const value={ok:false,provider:'GOAL API',httpStatus:r.status,error:r.status===401||r.status===403?'The API key was rejected or does not have access.':r.status===429?'The free request quota has been reached.':'GOAL API request failed.',limits};goalTestCache={at:Date.now(),value};return res.json(value,r.status);}
   const rows=Array.isArray(body.data)?body.data:Array.isArray(body.data?.fixtures)?body.data.fixtures:[];
   const value={ok:true,provider:'GOAL API',feed:'goal-test',message:'API key accepted; live fixtures endpoint responded successfully.',liveCount:rows.length,responseKeys:Object.keys(body||{}),sampleFixtureFields:rows[0]?Object.keys(rows[0]):[],limits};goalTestCache={at:Date.now(),value};return res.json(value);
  }
  if(['daily','live','competitions'].includes(feed)){const root=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=${encodeURIComponent(date)}&limit=500`),summaries=normalize(root),value=feed==='competitions'?{ok:true,provider:'ESPN',feed,data:{competitions:competitions(root)}}:{ok:true,provider:'ESPN',feed,generatedAt:new Date().toISOString(),data:{summaries,providers:{espn:true},count:summaries.length}};cache.set(key,{at:Date.now(),value});return res.json(value);}
  if(feed==='match'){const id=s(p.matchId).replace(/^espn:/,'');if(!/^\d+$/.test(id))return res.json({ok:false,error:'A valid ESPN match ID is required.'},400);const d=await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(league)}/summary?event=${encodeURIComponent(id)}`),plays=d.plays||d.keyEvents||[];return res.json({ok:true,provider:'ESPN',feed,data:{timeline:plays.map((x,i)=>({id:s(x.id||i),type:x.type?.text||x.type?.name||'EVENT',comment:x.text||x.shortText||'Match event',match_time:x.clock?.displayValue||x.clock?.value||''}))}});}
  return res.json({ok:false,error:'Unknown feed.'},400);
 }catch(e){error(`ESPN feed ${feed} failed: ${e.message}`);return res.json({ok:false,provider:'ESPN',error:'ESPN football data is temporarily unavailable.',upstreamStatus:e.message},502);}
};