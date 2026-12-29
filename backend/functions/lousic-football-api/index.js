// Lousic Matchday — ESPN-only football feed.
// No Sportradar credentials, requests, or paid API usage.
const CACHE = globalThis.__lousicEspnCache || (globalThis.__lousicEspnCache = new Map());
const CACHE_TTL = 15000;

const jsonFetch = async (url) => {
  const response = await fetch(url, {
    headers: {
      "Accept": "application/json, text/plain, */*",
      "Accept-Language": "en-US,en;q=0.9",
      "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
      "Referer": "https://www.espn.com/",
      "Origin": "https://www.espn.com"
    },
    signal: AbortSignal.timeout(12000)
  });
  const body = await response.text();
  if (!response.ok) throw new Error(`ESPN HTTP ${response.status}`);
  try { return JSON.parse(body); } catch { throw new Error("ESPN returned invalid JSON"); }
};

const safe = (v) => String(v || "");
function normalizeEspn(root) {
  const summaries = [];
  for (const event of root.events || []) {
    const competition = event.competitions?.[0];
    if (!competition) continue;
    const competitors = competition.competitors || [];
    const home = competitors.find(x => x.homeAway === "home") || competitors[0];
    const away = competitors.find(x => x.homeAway === "away") || competitors[1];
    if (!home || !away) continue;
    const status = competition.status || event.status || {};
    const type = status.type || {};
    const state = safe(type.state || "pre").toLowerCase();
    const name = safe(type.name || "").toLowerCase();
    const matchStatus = state === "in"
      ? (name.includes("half") ? "halftime" : "in_progress")
      : state === "post" ? "finished"
      : (name.includes("postpon") ? "postponed"
      : name.includes("cancel") ? "cancelled"
      : name.includes("delay") ? "delayed" : "not_started");
    const league = event.league?.name || root.leagues?.[0]?.name ||
      event.season?.slug?.replace(/-/g, " ") || "ESPN SOCCER";
    const leagueCode = event.league?.abbreviation || root.leagues?.[0]?.abbreviation || "all";
    const leagueLogo = event.league?.logo || event.league?.logos?.[0]?.href ||
      root.leagues?.[0]?.logos?.[0]?.href || root.leagues?.[0]?.logo || "";
    summaries.push({
      provider: "ESPN",
      espn_id: safe(event.id),
      sport_event: {
        id: `espn:${safe(event.id)}`,
        start_time: safe(event.date),
        sport_event_context: { competition: { id: `espn:${leagueCode}`, name: league, logo: leagueLogo } },
        competitors: [
          { qualifier: "home", name: home.team?.displayName || home.team?.name || "Home", id: safe(home.team?.id), logo: home.team?.logo || "" },
          { qualifier: "away", name: away.team?.displayName || away.team?.name || "Away", id: safe(away.team?.id), logo: away.team?.logo || "" }
        ]
      },
      sport_event_status: {
        status: matchStatus, match_status: matchStatus,
        home_score: Number(home.score || 0), away_score: Number(away.score || 0),
        clock: { played: safe(status.displayClock) }, period: Number(status.period || 0),
        detail: safe(type.shortDetail || type.detail || type.description ||
          (matchStatus === "finished" ? "FT" : matchStatus === "in_progress" ? "LIVE" :
          matchStatus === "postponed" ? "POSTPONED" : "Scheduled"))
      },
      _espn: { league: leagueCode, id: safe(event.id) }
    });
  }
  return summaries;
}
function competitionRows(root) {
  const rows = new Map();
  for (const league of root.leagues || []) {
    const id = safe(league.abbreviation || league.id);
    const name = safe(league.name);
    if (id && name) rows.set(id, { id: `espn:${id}`, name, logo: league.logo || league.logos?.[0]?.href || "" });
  }
  for (const event of root.events || []) {
    const league = event.league || {};
    const id = safe(league.abbreviation);
    const name = safe(league.name);
    if (id && name && !rows.has(id)) rows.set(id, { id: `espn:${id}`, name, logo: league.logo || league.logos?.[0]?.href || "" });
  }
  return [...rows.values()].sort((a,b) => a.name.localeCompare(b.name));
}

module.exports = async ({ req, res, log, error }) => {
  const params = req.query || {};
  const feed = safe(params.feed || "daily").toLowerCase();
  const date = safe(params.date || new Date().toISOString().slice(0,10)).replace(/-/g,"");
  const league = safe(params.league || "all").toLowerCase();
  const cacheKey = `${feed}:${date}:${params.matchId || ""}:${league}`;
  const cached = CACHE.get(cacheKey);
  if (cached && Date.now() - cached.at < CACHE_TTL) return res.json(cached.value);

  try {
    if (feed === "daily" || feed === "live" || feed === "competitions") {
      const url = `https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates=${encodeURIComponent(date)}`;
      const root = await jsonFetch(url);
      const summaries = normalizeEspn(root);
      const value = feed === "competitions"
        ? { ok: true, provider: "ESPN", feed, data: { competitions: competitionRows(root) } }
        : { ok: true, provider: "ESPN", feed, generatedAt: new Date().toISOString(),
            data: { summaries, providers: { espn: true }, count: summaries.length } };
      CACHE.set(cacheKey, { at: Date.now(), value });
      if (CACHE.size > 80) CACHE.delete(CACHE.keys().next().value);
      return res.json(value);
    }
    if (feed === "match") {
      const id = safe(params.matchId).replace(/^espn:/, "");
      if (!/^\d+$/.test(id)) return res.json({ ok: false, error: "A valid ESPN match ID is required." }, 400);
      const data = await jsonFetch(`https://site.api.espn.com/apis/site/v2/sports/soccer/${encodeURIComponent(league)}/summary?event=${encodeURIComponent(id)}`);
      const plays = data.plays || data.keyEvents || [];
      const timeline = plays.map((play, i) => ({
        id: safe(play.id || i), type: play.type?.text || play.type?.name || "EVENT",
        comment: play.text || play.shortText || play.type?.text || "Match event",
        match_time: play.clock?.displayValue || play.clock?.value || ""
      }));
      return res.json({ ok: true, provider: "ESPN", feed, data: { timeline } });
    }
    return res.json({ ok: false, error: "Unknown feed. Use daily, live, match or competitions." }, 400);
  } catch (e) {
    error(`ESPN feed ${feed} failed: ${e.message}`);
    return res.json({ ok: false, provider: "ESPN", error: "ESPN football data is temporarily unavailable.", upstreamStatus: e.message }, 502);
  }
};
