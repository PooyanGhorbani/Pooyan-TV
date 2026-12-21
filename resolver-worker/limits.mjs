/** Rate limiting, cost budget and constant-time comparison helpers (no external dependencies). */

const encoder = new TextEncoder();

export async function sha256(text) {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', encoder.encode(String(text))));
}

/** Constant-time comparison of two secrets via their SHA-256 digests (hides the length too). */
export async function secureEquals(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || !a || !b) return false;
  const [x, y] = await Promise.all([sha256(a), sha256(b)]);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

/** Sliding-window limiter held in isolate memory. Cheap first line of defence. */
export function createLimiter({ limit, windowMs, maxKeys = 4000 }) {
  const hits = new Map();
  return {
    /** @returns {{ok:boolean, retryAfter:number}} */
    take(key, now = Date.now()) {
      const cutoff = now - windowMs;
      let list = (hits.get(key) || []).filter(t => t > cutoff);
      if (list.length >= limit) {
        hits.set(key, list);
        return { ok: false, retryAfter: Math.max(1, Math.ceil((list[0] + windowMs - now) / 1000)) };
      }
      list.push(now);
      hits.set(key, list);
      if (hits.size > maxKeys) {
        for (const [k, v] of hits) { if (!v.length || v[v.length - 1] <= cutoff) hits.delete(k); if (hits.size <= maxKeys * 0.8) break; }
        while (hits.size > maxKeys) {
          const oldest = hits.keys().next().value;
          if (oldest === undefined) break;
          hits.delete(oldest);
        }
      }
      return { ok: true, retryAfter: 0 };
    },
    /** How many hits are currently counted for this key (does not consume). */
    count(key, now = Date.now()) { return (hits.get(key) || []).filter(t => t > now - windowMs).length; },
    size: () => hits.size,
  };
}

/**
 * Daily paid-call budget. KV is best-effort across isolates; reservation is serialized inside one isolate.
 * A globally exact cap needs a transactional counter.
 */
export function createBudget(env, localState = { day: '', used: 0 }) {
  const parsed = Number(env.DEEPSEEK_DAILY_LIMIT ?? 40);
  const limit = Number.isFinite(parsed) ? Math.max(0, Math.floor(parsed)) : 0;
  const today = (now) => new Date(now).toISOString().slice(0, 10);
  return {
    limit,
    async take(now = Date.now()) {
      const previous = localState.queue || Promise.resolve();
      let release;localState.queue=new Promise(resolve=>{release=resolve;});
      await previous;
      try {
      if (limit === 0) return false;
      const day = today(now);
      if (env.BUDGET_KV) {
        try {
          const key = 'deepseek:' + day;
          const used = Number(await env.BUDGET_KV.get(key)) || 0;
          if (used >= limit) return false;
          await env.BUDGET_KV.put(key, String(used + 1), { expirationTtl: 172800 });
          return true;
        } catch { /* KV outage must neither break the request nor lift the cap: use the per-isolate counter below */ }
      }
      if (localState.day !== day) { localState.day = day; localState.used = 0; }
      if (localState.used >= limit) return false;
      localState.used++;
      return true;
      } finally { release(); }
    },
  };
}

/** Small TTL cache (positive and negative results) so repeated requests never re-hit upstream. */
export function createTtlCache(maxEntries = 300) {
  const map = new Map();
  return {
    get(key, now = Date.now()) {
      const hit = map.get(key);
      if (!hit) return undefined;
      if (hit.expires <= now) { map.delete(key); return undefined; }
      return hit.value;
    },
    set(key, value, ttlMs, now = Date.now()) {
      if (map.has(key)) map.delete(key);
      else if (map.size >= maxEntries) map.delete(map.keys().next().value);
      map.set(key, { value, expires: now + ttlMs });
    },
  };
}
