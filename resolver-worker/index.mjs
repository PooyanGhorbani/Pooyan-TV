/**
 * Pooyan TV resolver (Cloudflare Worker) v0.9.10.
 *
 * It looks for a direct media URL that an AUTHORISED, configurable source publishes in explicit
 * HTML5 <video>/<source> markup on its public page. DeepSeek Search is only used to find
 * alternative public pages of the same entry; it can never supply a media link.
 *
 * It never logs in, never stores cookies or tokens, never posts forms, never follows iframes or
 * JavaScript players, and never touches DRM. Every candidate must pass an exact-host allowlist and
 * an HTTP media check. See sources.mjs for how sources are configured.
 */
import { loadSources, matchPage, mediaHostAllowed } from './sources.mjs';
import { createLimiter, createBudget, createTtlCache, secureEquals } from './limits.mjs';

export { loadSources, matchPage } from './sources.mjs';
export { secureEquals } from './limits.mjs';

const MAX_HTML = 600_000;
const MAX_BODY = 4096;
const MIN_TOKEN = 24;
const MAX_REDIRECTS = 2;
const VERSION = '0.9.10';

// ---------------------------------------------------------------- small helpers
function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff', ...extra },
  });
}
const fail = (status, code, message, extra) => json({ error: message, code }, status, extra);

/** Back-compat helper: canonical page URL for the default sources, or ''. */
export function publicPage(candidate, env = {}) {
  const m = matchPage(candidate, loadSources(env));
  return m ? m.url : '';
}
export function directMedia(candidate) {
  try { const u = new URL(candidate); return u.protocol === 'https:' && /\.(mp4|m4v|webm|m3u8|mpd)$/i.test(u.pathname); }
  catch { return false; }
}
function decodeEntities(s) {
  return s.replace(/&amp;/gi, '&').replace(/&quot;/gi, '"').replace(/&#39;|&apos;/gi, "'")
    .replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(Math.min(Number(n), 0x10ffff)))
    .replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(Math.min(parseInt(n, 16), 0x10ffff)));
}

/** Explicit HTML5 <video src> and nested <source src> only; scripts and iframes are ignored. */
export function videoCandidates(html, base, env = {}, source = null) {
  const out = [], seen = new Set();
  const add = (raw) => {
    try {
      const absolute = new URL(decodeEntities(raw.trim()), base).toString();
      if (directMedia(absolute) && mediaHostAllowed(absolute, source, env) && !seen.has(absolute)) { seen.add(absolute); out.push(absolute); }
    } catch { /* ignore malformed URLs */ }
  };
  for (const block of html.match(/<video\b[^>]*>(?:[\s\S]*?<\/video\s*>)?/gi) || []) {
    const open = block.match(/^<video\b[^>]*>/i)?.[0] || '';
    const src = open.match(/\bsrc\s*=\s*["']([^"']+)["']/i);
    if (src) add(src[1]);
    for (const tag of block.match(/<source\b[^>]*>/gi) || []) {
      const m = tag.match(/\bsrc\s*=\s*["']([^"']+)["']/i);
      if (m) add(m[1]);
    }
  }
  return out.slice(0, 8);
}

// ---------------------------------------------------------------- upstream access
const REDIRECT = new Set([301, 302, 303, 307, 308]);

/** Fetches a public HTML page. Redirects are followed only to another authorised page of the same source. */
async function fetchPublicHtml(url, source, sources, fetcher) {
  let current = url;
  for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
    const response = await fetcher(current, { method: 'GET', redirect: 'manual', headers: { Accept: 'text/html', 'User-Agent': 'PooyanTV-Resolver/' + VERSION } });
    if (REDIRECT.has(response.status)) {
      if (response.body) await response.body.cancel();
      const loc = (response.headers.get('location') || '').trim();
      if (!loc) return null;
      const target = matchPage(new URL(loc, current).toString(), sources);
      if (!target || target.source.id !== source.id) return null;
      current = target.url;
      continue;
    }
    if (response.status !== 200 || !(response.headers.get('content-type') || '').toLowerCase().includes('text/html')) {
      if (response.body) await response.body.cancel();
      return null;
    }
    if (Number(response.headers.get('content-length') || 0) > MAX_HTML) { if (response.body) await response.body.cancel(); return null; }
    const html = await readTextLimited(response, MAX_HTML);
    return html === null ? null : { html, url: current };
  }
  return null;
}

/**
 * Reads a body as text but stops (and cancels the stream) as soon as it exceeds `limit` bytes.
 * A response without Content-Length (chunked) can no longer exhaust the isolate's memory.
 * @returns {Promise<string|null>} null when the body is too large
 */
export async function readTextLimited(response, limit) {
  if (!response.body) { const t = await response.text(); return new TextEncoder().encode(t).length <= limit ? t : null; }
  const reader = response.body.getReader();
  const chunks = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > limit) { try { await reader.cancel(); } catch { /* already closed */ } return null; }
    chunks.push(value);
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const c of chunks) { bytes.set(c, offset); offset += c.byteLength; }
  return new TextDecoder('utf-8').decode(bytes);
}

const okType = (type) => /^(video\/|application\/(vnd\.apple\.mpegurl|x-mpegurl|dash\+xml|octet-stream))/i.test(type);

/** HEAD then a one-byte ranged GET; redirects only to other allowlisted media hosts. */
async function checkMedia(url, source, env, fetcher) {
  for (const method of ['HEAD', 'GET']) {
    let current = url;
    try {
      for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
        if (!directMedia(current) || !mediaHostAllowed(current, source, env)) return "";
        const response = await fetcher(current, { method, redirect: 'manual', headers: method === 'GET' ? { Range: 'bytes=0-0' } : {} });
        if (response.body) await response.body.cancel();
        if (REDIRECT.has(response.status)) {
          const loc = (response.headers.get('location') || '').trim();
          if (!loc) return "";
          current = new URL(loc, current).toString();
          continue;
        }
        const type = (response.headers.get('content-type') || '').split(';')[0].trim();
        if ([200, 206].includes(response.status) && okType(type)) return current;
        if ([401, 402, 403].includes(response.status)) return "";
        break;
      }
    } catch (e) { if (e?.name === 'AbortError') throw e; /* try the other method */ }
  }
  return "";
}

/** DeepSeek is only asked for alternative public pages of the SAME entry on the SAME source. */
async function searchAlternatePages(match, title, env, fetcher, sources) {
  if (!env.DEEPSEEK_API_KEY) return { pages: [], attempted: false, warning: 'DeepSeek key is not configured' };
  const trimmed = String(title || '').replace(/[\r\n"\\]/g, ' ').trim().slice(0, 80);
  if (!trimmed) return { pages: [], attempted: false, warning: 'Missing movie title' };
  const response = await fetcher('https://api.deepseek.com/v1/tools/search', {
    method: 'POST', redirect: 'manual',
    headers: { Authorization: 'Bearer ' + env.DEEPSEEK_API_KEY, 'Content-Type': 'application/json' },
    body: JSON.stringify({ query: `site:${match.source.canonicalHost} "${trimmed}"`, count: 6, need_content: false }),
  });
  if (!response.ok) {
    if (response.body) await response.body.cancel();
    return { pages: [], attempted: true, warning: response.status === 429 || response.status === 402 ? 'DeepSeek quota reached' : 'DeepSeek Search HTTP ' + response.status };
  }
  let data;
  try { data = await response.json(); } catch { return { pages: [], attempted: true, warning: 'DeepSeek returned invalid JSON' }; }
  const original = new URL(match.url).pathname.split('/');
  const pages = [];
  for (const item of Array.isArray(data?.results) ? data.results : []) {
    const alt = matchPage(String(item?.url || ''), sources);
    if (!alt || alt.url === match.url || alt.source.id !== match.source.id) continue;
    const parts = new URL(alt.url).pathname.split('/');
    // Identical entry only; no cross-title substitution.
    if (parts[1] === original[1] && parts[2]?.toLowerCase() === original[2]?.toLowerCase() && !pages.includes(alt.url)) pages.push(alt.url);
  }
  return { pages: pages.slice(0, 2), attempted: true, warning: '' };
}

// ---------------------------------------------------------------- request handling
/** Mutable per-isolate state (limiters, caches, budget); tests create their own. */
export function createState(env = {}) {
  return {
    pre: createLimiter({ limit: 60, windowMs: 60_000 }),
    authFailures: createLimiter({ limit: 8, windowMs: 10 * 60_000 }),
    perClient: createLimiter({ limit: Number(env.RATE_LIMIT_PER_MIN ?? 12), windowMs: 60_000 }),
    results: createTtlCache(300),
    searched: createTtlCache(300),
    budgetState: { day: '', used: 0 },
  };
}
let defaultState, defaultRate;
function stateFor(env){
  let limit=Number(env.RATE_LIMIT_PER_MIN ?? 12);
  if(!Number.isFinite(limit)||limit<1||limit>60)limit=12;
  if(!defaultState||defaultRate!==limit){defaultRate=limit;defaultState=createState({...env,RATE_LIMIT_PER_MIN:limit});}
  return defaultState;
}

function clientId(request) {
  // Only the header Cloudflare itself sets is trusted. X-Forwarded-For is client-controlled and
  // would let an attacker rotate identities to dodge the rate limit and the failed-token lockout.
  return (request.headers.get('CF-Connecting-IP') || 'unknown').trim().slice(0, 64);
}
const tooMany = (retryAfter, code = 'rate_limited') => fail(429, code, 'Too many requests', { 'Retry-After': String(retryAfter) });

async function readBody(request) {
  const declared = Number(request.headers.get('content-length') || 0);
  if (declared > MAX_BODY) return { error: fail(413, 'too_large', 'Request too large') };
  const text = await readTextLimited(request, MAX_BODY);
  if (text === null) return { error: fail(413, 'too_large', 'Request too large') };
  try {
    const value = JSON.parse(text);
    if (!value || typeof value !== 'object' || Array.isArray(value)) throw new Error('shape');
    return { value };
  } catch { return { error: fail(400, 'bad_json', 'Invalid JSON') }; }
}

export async function handle(request, env = {}, fetcher = fetch, state = stateFor(env)) {
  const requestUrl = new URL(request.url);
  if (request.method === 'GET' && requestUrl.pathname === '/health') return json({ ok: true, service: 'Pooyan TV Resolver', version: VERSION });
  if (requestUrl.pathname !== '/resolve' || request.method !== 'POST') return fail(404, 'not_found', 'Not found');

  if (typeof env.TV_ACCESS_TOKEN !== 'string' || env.TV_ACCESS_TOKEN.length < MIN_TOKEN)
    return fail(503, 'not_configured', 'Resolver is not configured');

  const client = clientId(request);
  const pre = state.pre.take(client);
  if (!pre.ok) return tooMany(pre.retryAfter);
  if (state.authFailures.count(client) >= 8) return tooMany(60, 'locked_out');

  const supplied = request.headers.get('X-Pooyan-Token') || '';
  if (supplied.length > 256 || !(await secureEquals(supplied, env.TV_ACCESS_TOKEN))) {
    state.authFailures.take(client);
    return fail(401, 'unauthorized', 'Unauthorized');
  }
  if (env.RATE_LIMITER?.limit) {                                  // optional Cloudflare Rate Limiting binding
    try { const r = await env.RATE_LIMITER.limit({ key: 'resolve:' + client }); if (r && r.success === false) return tooMany(30); } catch { /* binding trouble must not block service */ }
  }
  const quota = state.perClient.take(client);
  if (!quota.ok) return tooMany(quota.retryAfter);

  if (!(request.headers.get('content-type') || '').toLowerCase().includes('application/json')) return fail(415, 'bad_type', 'JSON body required');
  const body = await readBody(request);
  if (body.error) return body.error;
  const sources = loadSources(env);
  const match = matchPage(String(body.value.pageUrl || ''), sources);
  if (!match || typeof body.value.title !== 'string' || body.value.title.length > 128) return fail(400, 'invalid_input', 'Invalid page/title');

  const cached = state.results.get(match.url);
  if (cached) return json({ ...cached, cached: true });

  const controller = new AbortController();
  const deadline = setTimeout(() => controller.abort(), 16_000);
  const upstream = fetcher;
  const call = (url, options = {}) => upstream(url, { ...options, signal: controller.signal });
  const finish = (payload, ttlMs) => { state.results.set(match.url, payload, ttlMs); return json(payload); };
  try {
    const page = await fetchPublicHtml(match.url, match.source, sources, call);
    if (page === null) return finish({ status: 'unavailable', reason: 'Public page is inaccessible or not HTML', searchUsed: false }, 60_000);
    for (const candidate of videoCandidates(page.html, page.url, env, match.source)) {
      const verified = await checkMedia(candidate, match.source, env, call);
      if (verified) return finish({ status: 'playable', mediaUrl: verified, verified: true, searchUsed: false }, 5 * 60_000);
    }
    let search = { pages: [], attempted: false, warning: '' };
    if (match.source.search) {
      if (!env.DEEPSEEK_API_KEY || !body.value.title.trim()) search.warning = 'DeepSeek key or title is not configured';
      else if (state.searched.get(match.url)) search.warning = 'Search was already tried recently for this page';
      else {
        if (!(await createBudget(env, state.budgetState).take())) search.warning = 'Daily DeepSeek budget reached';
        else {
          state.searched.set(match.url, true, 6 * 3600_000);
          search = await searchAlternatePages(match, body.value.title, env, call, sources);
        }
      }
    }
    for (const alternate of search.pages) {
      const alt = await fetchPublicHtml(alternate, match.source, sources, call);
      if (!alt) continue;
      for (const candidate of videoCandidates(alt.html, alt.url, env, match.source)) {
        const verified = await checkMedia(candidate, match.source, env, call);
        if (verified) return finish({ status: 'playable', mediaUrl: verified, verified: true, searchUsed: true }, 5 * 60_000);
      }
    }
    return finish({ status: 'unavailable', searchUsed: search.attempted,
      reason: search.warning || 'No verified public direct media URL; an authorised playback integration may be required' }, 2 * 60_000);
  } catch (e) {
    if (e?.name === 'AbortError') return json({ status: 'error', code: 'timeout', reason: 'Upstream timed out' }, 504);
    return json({ status: 'error', code: 'upstream', reason: 'Upstream request failed' }, 502);   // no internal details are leaked
  } finally { clearTimeout(deadline); }
}

export default { async fetch(request, env) { return handle(request, env); } };
