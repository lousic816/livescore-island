const cache = globalThis.__lousicFootballCache ??= new Map();

function response(res, data, status = 200, headers = {}) {
  return res.json(data, status, {
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    ...headers,
  });
}

export default async ({ req, res, log, error }) => {
  try {
    const body = req.bodyJson ?? {};
    const target = typeof body.target === "string" ? body.target : "";
    if (!target.startsWith("/apis/site/v2/sports/soccer/") ||
        target.includes("://") || target.includes("..") || target.length > 1800) {
      return response(res, { error: "Invalid football data path." }, 400);
    }

    const upstream = new URL(target, "https://site.api.espn.com");
    if (upstream.hostname !== "site.api.espn.com") {
      return response(res, { error: "Upstream host is not allowed." }, 400);
    }

    const key = upstream.toString();
    const now = Date.now();
    const cached = cache.get(key);
    const isScoreboard = upstream.pathname.endsWith("/scoreboard");
    const ttl = isScoreboard ? 12000 : upstream.pathname.endsWith("/summary") ? 25000 : 300000;

    if (cached && now - cached.savedAt < ttl) {
      return response(res, cached.data, 200, { "X-Lousic-Cache": "HIT" });
    }

    try {
      const upstreamResponse = await fetch(key, {
        headers: {
          "Accept": "application/json",
          "User-Agent": "LousicFootball/2.1 (Android; live scores)",
          "Referer": "https://www.espn.com/",
        },
        signal: AbortSignal.timeout(9000),
      });
      if (!upstreamResponse.ok) {
        if (cached) return response(res, cached.data, 200, { "X-Lousic-Cache": "STALE" });
        return response(res, { error: "Football data provider returned an error.", status: upstreamResponse.status }, upstreamResponse.status);
      }
      const data = await upstreamResponse.json();
      cache.set(key, { data, savedAt: now });
      // Keep the in-memory cache bounded on long-lived instances.
      if (cache.size > 250) {
        const oldest = cache.keys().next().value;
        if (oldest) cache.delete(oldest);
      }
      return response(res, data, 200, { "X-Lousic-Cache": "MISS" });
    } catch (fetchError) {
      if (cached) return response(res, cached.data, 200, { "X-Lousic-Cache": "STALE" });
      throw fetchError;
    }
  } catch (err) {
    error(String(err?.stack ?? err));
    return response(res, { error: "Football data is temporarily unavailable." }, 502);
  }
};
