/**
 * Authorized, configurable content sources for the resolver.
 *
 * A source is a site whose PUBLIC pages the operator is entitled to read. The resolver only ever
 * reads explicit HTML5 <video>/<source> markup from such pages; it never logs in, never keeps
 * cookies or session tokens, never posts forms and never touches DRM-protected or tokenised players.
 *
 * Operators may replace or extend the list with the SOURCES_JSON variable (a JSON array):
 *   [{"id":"my-library","pageHosts":["media.example.org"],
 *     "pathPattern":"^/(movie|series)/[a-z0-9-]+/?$",
 *     "mediaHosts":["cdn.example.org"],"search":false}]
 */
export const DEFAULT_MEDIA_HOSTS = ['farsiplex.com', 'www.farsiplex.com', 'pl.farsiplex.buzz'];

export const DEFAULT_SOURCES = [{
  id: 'farsiplex',
  pageHosts: ['farsiplex.com', 'www.farsiplex.com'],
  canonicalHost: 'farsiplex.com',
  pathPattern: '^/(movie|tvshow|episode)/[^/]+/?$',
  mediaHosts: DEFAULT_MEDIA_HOSTS,
  search: true,
}];

const HOST = /^(?=.{1,253}$)([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63}$/;

export function isPlainHostname(host) {
  return typeof host === 'string' && HOST.test(host) && !/^\d+(\.\d+)*$/.test(host);
}

function cleanSource(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const id = String(raw.id || '').toLowerCase();
  if (!/^[a-z0-9-]{1,32}$/.test(id)) return null;
  const pageHosts = (Array.isArray(raw.pageHosts) ? raw.pageHosts : []).map(h => String(h).toLowerCase()).filter(isPlainHostname).slice(0, 4);
  if (!pageHosts.length) return null;
  let re;
  try { if (typeof raw.pathPattern !== 'string' || raw.pathPattern.length > 160) return null; re = new RegExp(raw.pathPattern, 'i'); }
  catch { return null; }
  const mediaHosts = (Array.isArray(raw.mediaHosts) ? raw.mediaHosts : []).map(h => String(h).toLowerCase()).filter(isPlainHostname).slice(0, 8);
  return {
    id, pageHosts, canonicalHost: pageHosts[0], pathPattern: raw.pathPattern, mediaHosts,
    search: raw.search === true, _re: re,
  };
}

/** Returns the validated source list; falls back to the defaults when the variable is absent or invalid. */
export function loadSources(env = {}) {
  const defaults = DEFAULT_SOURCES.map(s => cleanSource(s));
  if (!env.SOURCES_JSON) return defaults;
  try {
    const parsed = JSON.parse(env.SOURCES_JSON);
    const list = (Array.isArray(parsed) ? parsed : []).slice(0, 6).map(cleanSource).filter(Boolean);
    return list.length ? list : defaults;
  } catch { return defaults; }
}

/** Canonical https page URL plus its source, or null when the URL is not an authorised public page. */
export function matchPage(candidate, sources) {
  let u;
  try { u = new URL(candidate); } catch { return null; }
  if (u.protocol !== 'https:' || u.port || u.username || u.password) return null;
  const host = u.hostname.toLowerCase();
  for (const source of sources) {
    if (!source.pageHosts.includes(host)) continue;
    if (!source._re.test(u.pathname)) continue;
    const path = u.pathname.endsWith('/') ? u.pathname : u.pathname + '/';
    return { source, url: 'https://' + source.canonicalHost + path };
  }
  return null;
}

/** Exact-host allowlist: operator-wide MEDIA_ALLOWED_HOSTS plus the source's own media hosts. */
export function mediaHostAllowed(url, source, env = {}) {
  let u;
  try { u = new URL(url); } catch { return false; }
  if (u.protocol !== 'https:' || u.username || u.password || u.port) return false;
  const extra = String(env.MEDIA_ALLOWED_HOSTS || DEFAULT_MEDIA_HOSTS.join(',')).split(',').map(s => s.trim().toLowerCase()).filter(Boolean);
  const hosts = new Set([...extra, ...((source && source.mediaHosts) || [])]);
  return hosts.has(u.hostname.toLowerCase());
}
