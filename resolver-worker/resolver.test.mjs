import test from 'node:test';
import { webcrypto } from 'node:crypto';
if (!globalThis.crypto) globalThis.crypto = webcrypto;
import assert from 'node:assert/strict';
import { publicPage, videoCandidates, directMedia, handle, createState, loadSources, matchPage, secureEquals, readTextLimited } from './index.mjs';
import { createBudget, createLimiter, createTtlCache } from './limits.mjs';

const TOKEN = 'secret-access-code-0123456789';
const env = () => ({ TV_ACCESS_TOKEN: TOKEN, DEEPSEEK_API_KEY: 'dummy', MEDIA_ALLOWED_HOSTS: 'cdn.example.com,farsiplex.com' });
const page = 'https://farsiplex.com/movie/sample/';
const request = (url = page, title = 'Sample', token = TOKEN, extra = {}) => new Request('https://myworker.workers.dev/resolve', {
  method: 'POST', headers: { 'X-Pooyan-Token': token, 'Content-Type': 'application/json', ...extra }, body: JSON.stringify({ pageUrl: url, title }) });
const resp = (status, type, body = '') => new Response(body, { status, headers: { 'Content-Type': type } });
const never = () => { throw Error('must not call upstream'); };
const run = (req, e = env(), fetcher = never) => handle(req, e, fetcher, createState(e));
const html = (body) => resp(200, 'text/html', body);
const playablePage = (url) => url === page ? html('<video><source src="https://cdn.example.com/film.mp4"></video>') : null;

test('page allowlist rejects external host, redirect tricks, userinfo, IP, other paths', () => {
  assert.equal(publicPage(page), page);
  assert.equal(publicPage('https://farsiplex.com/movie/sample'), page);
  for (const bad of ['https://farsiplex.com.evil.test/movie/sample/', 'https://farsiplex.com@evil.test/movie/sample/',
    'http://farsiplex.com/movie/sample/', 'https://farsiplex.com/wp-admin/', 'https://farsiplex.com:8443/movie/a/', 'https://1.2.3.4/movie/a/'])
    assert.equal(publicPage(bad), '', bad);
});

test('only explicit HTML5 video tags and allowlisted hosts', () => {
  const doc = '<iframe src="https://cdn.example.com/private.mp4"></iframe><script>url="https://cdn.example.com/script.mp4"</script><video><source src="https://cdn.example.com/good.m3u8?token=public"></video><video src="http://cdn.example.com/insecure.mp4"></video><video src="https://evil.example/x.mp4"></video>';
  assert.deepEqual(videoCandidates(doc, page, env()), ['https://cdn.example.com/good.m3u8?token=public']);
  assert.equal(directMedia('https://cdn.example.com/a.m3u8?x=1'), true);
  assert.equal(directMedia('https://cdn.example.com/watch/episode'), false);
});

// ------------------------------------------------------------------ authentication
test('token is mandatory; wrong, missing or oversized tokens never reach upstream', async () => {
  assert.equal((await run(request(page, 'S', 'wrong'))).status, 401);
  assert.equal((await run(request(page, 'S', ''))).status, 401);
  assert.equal((await run(request(page, 'S', 'x'.repeat(300)))).status, 401);
  assert.equal((await run(request('https://evil.test/movie/a/'))).status, 400);
});

test('a short or absent server token disables the service instead of accepting anything', async () => {
  assert.equal((await run(request(), { ...env(), TV_ACCESS_TOKEN: 'short' })).status, 503);
  assert.equal((await run(request(), { ...env(), TV_ACCESS_TOKEN: undefined })).status, 503);
});

test('secureEquals compares by digest', async () => {
  assert.equal(await secureEquals('abc', 'abc'), true);
  assert.equal(await secureEquals('abc', 'abd'), false);
  assert.equal(await secureEquals('abc', 'abcd'), false);
  assert.equal(await secureEquals('', ''), false);
  assert.equal(await secureEquals(undefined, 'a'), false);
});

test('repeated bad tokens lock the client out, even for the correct token', async () => {
  const e = env(), state = createState(e);
  for (let i = 0; i < 8; i++) assert.equal((await handle(request(page, 'S', 'bad' + i, { 'CF-Connecting-IP': '9.9.9.9' }), e, never, state)).status, 401);
  const locked = await handle(request(page, 'S', TOKEN, { 'CF-Connecting-IP': '9.9.9.9' }), e, never, state);
  assert.equal(locked.status, 429);
  assert.ok(Number(locked.headers.get('Retry-After')) > 0);
  const other = await handle(request(page, 'S', 'bad', { 'CF-Connecting-IP': '8.8.8.8' }), e, never, state);
  assert.equal(other.status, 401, 'other clients are not locked');
});

// ------------------------------------------------------------------ rate limits and cost
test('per-client rate limit answers 429 with Retry-After', async () => {
  const e = { ...env(), RATE_LIMIT_PER_MIN: '2' }, state = createState(e);
  const mock = async (url) => { if (url === page) return resp(404, 'text/html'); throw Error('unexpected ' + url); };
  e.DEEPSEEK_API_KEY = '';
  assert.equal((await handle(request(), e, mock, state)).status, 200);
  state.results = { get: () => undefined, set() {} };      // force real work again
  assert.equal((await handle(request(), e, mock, state)).status, 200);
  const third = await handle(request(), e, mock, state);
  assert.equal(third.status, 429);
  assert.ok(Number(third.headers.get('Retry-After')) >= 1);
});

test('Cloudflare Rate Limiting binding can veto a request', async () => {
  const e = { ...env(), RATE_LIMITER: { limit: async () => ({ success: false }) } };
  assert.equal((await run(request(), e)).status, 429);
  const broken = { ...env(), RATE_LIMITER: { limit: async () => { throw Error('binding down'); } } };
  assert.equal((await run(request(), broken, async () => resp(404, 'text/html'))).status, 200, 'binding errors fail open');
});

test('DeepSeek daily budget stops paid searches', async () => {
  const e = { ...env(), DEEPSEEK_DAILY_LIMIT: '0' };
  let searched = false;
  const mock = async (url) => { if (url === page) return html('<p>nothing</p>'); if (url.includes('deepseek')) searched = true; throw Error('unexpected ' + url); };
  const state = createState(e);
  const data = await (await handle(request(), e, mock, state)).json();
  assert.equal(state.searched.get(page), undefined);
  assert.equal(searched, false);
  assert.equal(data.status, 'unavailable');
  assert.match(data.reason, /budget/i);
});

test('budget counts each paid search and a page is searched at most once per cool-down', async () => {
  const e = { ...env(), DEEPSEEK_DAILY_LIMIT: '1' }, state = createState(e);
  let calls = 0;
  const mock = async (url) => { if (url === page) return html('<p>x</p>'); if (url.includes('deepseek')) { calls++; return resp(200, 'application/json', '{"results":[]}'); } throw Error(url); };
  await handle(request(), e, mock, state);
  state.results = { get: () => undefined, set() {} };
  await handle(request(), e, mock, state);
  assert.equal(calls, 1);
});

test('results are cached so repeated requests do not hit upstream again', async () => {
  const e = env(), state = createState(e);
  let hits = 0;
  const mock = async (url) => { hits++; if (url === page) return html('<video src="https://cdn.example.com/film.mp4"></video>'); if (url.endsWith('film.mp4')) return resp(206, 'video/mp4', 'x'); throw Error(url); };
  const first = await (await handle(request(), e, mock, state)).json();
  const before = hits;
  const second = await (await handle(request(), e, mock, state)).json();
  assert.equal(first.status, 'playable');
  assert.equal(second.cached, true);
  assert.equal(hits, before);
});

// ------------------------------------------------------------------ input validation
test('body must be small JSON object with a JSON content type', async () => {
  const post = (body, headers = { 'Content-Type': 'application/json' }) => new Request('https://w.dev/resolve', { method: 'POST', headers: { 'X-Pooyan-Token': TOKEN, ...headers }, body });
  assert.equal((await run(post('{"pageUrl":"x"', undefined))).status, 400);
  assert.equal((await run(post('[1,2]'))).status, 400);
  assert.equal((await run(post('{}', { 'Content-Type': 'text/plain' }))).status, 415);
  assert.equal((await run(post(JSON.stringify({ pageUrl: page, title: 'x'.repeat(5000) })))).status, 413);
  assert.equal((await run(post(JSON.stringify({ pageUrl: page, title: 'x'.repeat(200) })))).status, 400);
  assert.equal((await run(new Request('https://w.dev/resolve', { method: 'GET' }))).status, 404);
});

test('health endpoint reveals no configuration state', async () => {
  const data = await (await run(new Request('https://w.dev/health'))).json();
  assert.deepEqual(Object.keys(data).sort(), ['ok', 'service', 'version']);
});

// ------------------------------------------------------------------ playback logic
test('verified HTML5 media produces a candidate and does not invoke DeepSeek', async () => {
  let search = false;
  const mock = async (url) => {
    const p = playablePage(url); if (p) return p;
    if (url === 'https://cdn.example.com/film.mp4') return resp(206, 'video/mp4', 'x');
    if (url.includes('api.deepseek.com')) search = true;
    throw Error('unexpected URL: ' + url);
  };
  const response = await run(request(), env(), mock);
  assert.equal(response.status, 200);
  const data = await response.json();
  assert.equal(data.status, 'playable'); assert.equal(data.verified, true); assert.equal(search, false);
});

test('DeepSeek cannot invent a link absent from public HTML', async () => {
  let searched = false;
  const mock = async (url) => {
    if (url === page) return html('<iframe src="https://cdn.example.com/video.mp4"></iframe>');
    if (url === 'https://api.deepseek.com/v1/tools/search') {
      searched = true;
      return resp(200, 'application/json', JSON.stringify({ results: [{ url: 'https://cdn.example.com/imaginary.mp4' }, { url: 'https://farsiplex.com/movie/not-the-movie/' }] }));
    }
    throw Error('unexpected ' + url);
  };
  const data = await (await run(request(), env(), mock)).json();
  assert.equal(data.status, 'unavailable'); assert.equal(data.searchUsed, true); assert.equal(searched, true);
});

test('an alternate page of the SAME entry is followed, a different entry is not', async () => {
  const alt = 'https://www.farsiplex.com/movie/sample/';
  const fetched = [];
  const mock = async (url) => {
    fetched.push(url);
    if (url === page) return html('<p>no video</p>');
    if (url === 'https://api.deepseek.com/v1/tools/search') return resp(200, 'application/json', JSON.stringify({ results: [{ url: alt }, { url: 'https://farsiplex.com/movie/other/' }] }));
    if (url === 'https://farsiplex.com/movie/sample/') return html('<p>still none</p>');
    throw Error('unexpected ' + url);
  };
  const data = await (await run(request(), env(), mock)).json();
  assert.equal(data.status, 'unavailable');
  assert.ok(!fetched.includes('https://farsiplex.com/movie/other/'));
});

test('DeepSeek failures degrade gracefully', async () => {
  for (const reply of [() => resp(429, 'text/plain', 'slow down'), () => resp(500, 'text/plain', 'oops'), () => resp(200, 'application/json', 'not json')]) {
    const mock = async (url) => { if (url === page) return html('<p>x</p>'); if (url.includes('deepseek')) return reply(); throw Error(url); };
    const response = await run(request(), env(), mock);
    assert.equal(response.status, 200);
    assert.equal((await response.json()).status, 'unavailable');
  }
});

test('unverified or forbidden remote video is not called playable', async () => {
  const mock = async (url) => {
    if (url === page) return html('<video src="https://cdn.example.com/movie.mp4"></video>');
    if (url === 'https://cdn.example.com/movie.mp4') return resp(403, 'text/html', 'denied');
    if (url === 'https://api.deepseek.com/v1/tools/search') return resp(200, 'application/json', '{"results":[]}');
    throw Error('unexpected ' + url);
  };
  assert.equal((await (await run(request(), env(), mock)).json()).status, 'unavailable');
});

// ------------------------------------------------------------------ redirects
test('page redirect to another page of the same source is followed, to another host is refused', async () => {
  const good = async (url) => {
    if (url === page) return new Response(null, { status: 301, headers: { location: '/movie/sample-2024/' } });
    if (url === 'https://farsiplex.com/movie/sample-2024/') return html('<video src="https://cdn.example.com/film.mp4"></video>');
    if (url === 'https://cdn.example.com/film.mp4') return resp(206, 'video/mp4', 'x');
    throw Error('unexpected ' + url);
  };
  assert.equal((await (await run(request(), env(), good)).json()).status, 'playable');

  const loop = async (url) => new Response(null, { status: 302, headers: { location: url.endsWith('-a/') ? '/movie/sample-b/' : '/movie/sample-a/' } });
  assert.equal((await (await run(request(), { ...env(), DEEPSEEK_API_KEY: '' }, loop)).json()).status, 'unavailable', 'redirect loops stop after two hops');

  const evil = async (url) => {
    if (url === page) return new Response(null, { status: 302, headers: { location: 'https://evil.example/player/' } });
    throw Error('must not follow ' + url);
  };
  assert.equal((await (await run(request(), env(), evil)).json()).status, 'unavailable');
});

test('media redirect is followed only to allowlisted media hosts', async () => {
  const redirectTo = (target) => async (url) => {
    if (url === page) return html('<video src="https://cdn.example.com/film.mp4"></video>');
    if (url === 'https://cdn.example.com/film.mp4') return new Response(null, { status: 302, headers: { location: target } });
    if (url === 'https://cdn.example.com/real.mp4') return resp(206, 'video/mp4', 'x');
    if (url.includes('deepseek')) return resp(200, 'application/json', '{"results":[]}');
    throw Error('must not request ' + url);
  };
  assert.equal((await (await run(request(), env(), redirectTo('https://cdn.example.com/real.mp4'))).json()).status, 'playable');
  assert.equal((await (await run(request(), env(), redirectTo('https://evil.example/real.mp4'))).json()).status, 'unavailable');
});

// ------------------------------------------------------------------ errors
test('timeouts map to 504 and internal errors never leak details', async () => {
  const abort = async () => { const e = new Error('aborted'); e.name = 'AbortError'; throw e; };
  assert.equal((await run(request(), env(), abort)).status, 504);
  const boom = async () => { throw new Error('secret internal path /etc/passwd'); };
  const response = await run(request(), env(), boom);
  assert.equal(response.status, 502);
  assert.ok(!(await response.text()).includes('passwd'));
});

// ------------------------------------------------------------------ authorised sources only
test('session-cookie / form-post players are never used', async () => {
  const calls = [];
  const mock = async (url, opt = {}) => {
    calls.push({ url, method: opt.method, cookie: opt.headers?.Cookie });
    if (url === page) return html(`<form id='watch-123' action='https://farsiplex.com/play/' method='post'><input name='id' value='123'/></form>`);
    if (url.includes('deepseek')) return resp(200, 'application/json', '{"results":[]}');
    throw Error('unexpected ' + url);
  };
  const data = await (await run(request(), env(), mock)).json();
  assert.equal(data.status, 'unavailable');
  assert.ok(calls.every(c => c.method !== 'POST' || c.url.includes('deepseek')), 'no form POST to the site');
  assert.ok(calls.every(c => !c.cookie), 'no cookies are ever replayed');
  assert.ok(!calls.some(c => c.url.includes('/play/') || c.url.includes('jwplayer')));
});

test('operators can configure their own authorised source', async () => {
  const e = { ...env(), SOURCES_JSON: JSON.stringify([{ id: 'library', pageHosts: ['media.example.org'], pathPattern: '^/title/[a-z0-9-]+/?$', mediaHosts: ['cdn.example.org'] }]) };
  const custom = 'https://media.example.org/title/film-1/';
  const mock = async (url) => {
    if (url === custom) return html('<video src="https://cdn.example.org/a.mp4"></video>');
    if (url === 'https://cdn.example.org/a.mp4') return resp(206, 'video/mp4', 'x');
    throw Error('unexpected ' + url);
  };
  const data = await (await run(request(custom), e, mock)).json();
  assert.equal(data.status, 'playable');
  assert.equal((await run(request(page), e)).status, 400, 'default source is replaced');
});

test('invalid source configuration falls back safely', () => {
  assert.equal(loadSources({ SOURCES_JSON: 'not json' })[0].id, 'farsiplex');
  const dropped = loadSources({ SOURCES_JSON: JSON.stringify([
    { id: 'ip', pageHosts: ['10.0.0.1'], pathPattern: '.*' },
    { id: 'wild', pageHosts: ['*.example.com'], pathPattern: '.*' },
    { id: 'badre', pageHosts: ['ok.example.com'], pathPattern: '(' }]) });
  assert.equal(dropped[0].id, 'farsiplex');
  assert.equal(matchPage('https://10.0.0.1/a/', dropped), null);
});

test('v0.9.1 production state honors RATE_LIMIT_PER_MIN without injected test state', async () => {
  const e={...env(),RATE_LIMIT_PER_MIN:'1',DEEPSEEK_API_KEY:''};
  const req=()=>request(page,'Sample',TOKEN,{'CF-Connecting-IP':'8.8.4.4'});
  const mock=async()=>resp(404,'text/html');
  assert.equal((await handle(req(),e,mock)).status,200);
  assert.equal((await handle(req(),e,mock)).status,429);
});
test('v0.9.1 returns the final checked media URL', async () => {
  const mock=async(url)=>{
    if(url===page)return html('<video src="https://cdn.example.com/film.mp4"></video>');
    if(url.endsWith('/film.mp4'))return new Response(null,{status:302,headers:{location:'https://cdn.example.com/real.mp4'}});
    if(url.endsWith('/real.mp4'))return resp(206,'video/mp4','x');
    throw Error('unexpected');
  };
  const data=await (await run(request(),env(),mock)).json();
  assert.equal(data.mediaUrl,'https://cdn.example.com/real.mp4');
});
test('v0.9.1 missing optional key does not consume budget or reserve search', async () => {
  const e={...env(),DEEPSEEK_API_KEY:'',DEEPSEEK_DAILY_LIMIT:'1'},state=createState(e);
  const mock=async()=>html('<p>No direct video</p>');
  await handle(request(),e,mock,state);
  assert.equal(state.budgetState.used,0);
  assert.equal(state.searched.get(page),undefined);
});

// ------------------------------------------------------------------ hardening added after the v0.9.1 review
test('readTextLimited stops reading a chunked body that exceeds the limit', async () => {
  let pulled = 0;
  const stream = new ReadableStream({ pull(controller) { pulled++; controller.enqueue(new TextEncoder().encode('x'.repeat(1000))); if (pulled > 10_000) controller.close(); } });
  assert.equal(await readTextLimited(new Response(stream), 5000), null);
  assert.ok(pulled < 50, 'reader must stop pulling soon after the limit (pulled ' + pulled + ')');
  assert.equal(await readTextLimited(new Response('سلام <video>'), 5000), 'سلام <video>');
  assert.equal(await readTextLimited(new Response(''), 10), '');
});

test('an oversized page without Content-Length is treated as unavailable', async () => {
  const e = env(), big = 'a'.repeat(700_000);
  const fetcher = async (url) => { if (url === page) return new Response(new ReadableStream({ start(c) { c.enqueue(new TextEncoder().encode(big)); c.close(); } }), { status: 200, headers: { 'Content-Type': 'text/html' } }); throw Error('unexpected ' + url); };
  e.DEEPSEEK_API_KEY = '';
  const r = await run(request(), e, fetcher);
  assert.equal((await r.json()).status, 'unavailable');
});

test('X-Forwarded-For cannot be used to dodge the failed-token lockout', async () => {
  const e = env(), state = createState(e);
  for (let i = 0; i < 8; i++) await handle(request(page, 'S', 'bad' + i, { 'X-Forwarded-For': '10.0.0.' + i }), e, never, state);
  const r = await handle(request(page, 'S', TOKEN, { 'X-Forwarded-For': '10.9.9.9' }), e, never, state);
  assert.equal(r.status, 429);
});

test('a failing KV namespace degrades to the per-isolate budget instead of throwing', async () => {
  const kv = { get: async () => { throw new Error('kv down'); }, put: async () => { throw new Error('kv down'); } };
  const budget = createBudget({ DEEPSEEK_DAILY_LIMIT: '2', BUDGET_KV: kv }, { day: '', used: 0 });
  assert.equal(await budget.take(), true);
  assert.equal(await budget.take(), true);
  assert.equal(await budget.take(), false, 'the cap still holds while KV is down');
});

test('oversized streamed request is cancelled before the remaining body is read', async () => {
  let cancelled = false;
  const stream = new ReadableStream({
    start(c) { c.enqueue(new Uint8Array(4096)); c.enqueue(new Uint8Array(1)); },
    cancel() { cancelled = true; }
  });
  const req = new Request('https://w.dev/resolve', {
    method:'POST', headers:{'X-Pooyan-Token':TOKEN, 'Content-Type':'application/json'},
    body:stream, duplex:'half'
  });
  assert.equal((await run(req)).status,413);
  assert.equal(cancelled,true);
});


// ------------------------------------------------------------------ v0.9.9 Final Optimization regressions
test('v0.9.9 redirect with missing or blank Location fails immediately without looping', async () => {
  let calls = 0;
  const mock = async (url) => {
    calls++;
    if (url === page) return new Response(null, { status: 302 });
    throw Error('unexpected ' + url);
  };
  const e = { ...env(), DEEPSEEK_API_KEY: '' };
  assert.equal((await (await run(request(), e, mock)).json()).status, 'unavailable');
  assert.equal(calls, 1);

  let mediaCalls = 0;
  const mediaMock = async (url) => {
    if (url === page) return html('<video src="https://cdn.example.com/film.mp4"></video>');
    if (url.endsWith('film.mp4')) { mediaCalls++; return new Response(null, { status: 302, headers: { location: '   ' } }); }
    throw Error('unexpected ' + url);
  };
  assert.equal((await (await run(request(), e, mediaMock)).json()).status, 'unavailable');
  assert.equal(mediaCalls, 1); // malformed redirect is terminal; no GET fallback or loop
});

test('v0.9.9 createLimiter enforces maxKeys even under non-expired unique key flood', () => {
  const lim = createLimiter({ limit: 5, windowMs: 60_000, maxKeys: 10 });
  for (let i = 0; i < 40; i++) lim.take('client-' + i, 1000);
  assert.ok(lim.size() <= 10, 'limiter must never exceed maxKeys, got ' + lim.size());
});

test('v0.9.9 createTtlCache update at capacity does not evict another entry', () => {
  const cache = createTtlCache(2);
  cache.set('a', 1, 10_000, 100);
  cache.set('b', 2, 10_000, 100);
  cache.set('a', 3, 10_000, 200);
  assert.equal(cache.get('a', 200), 3);
  assert.equal(cache.get('b', 200), 2);
});

test('v0.9.9 explicit empty MEDIA_ALLOWED_HOSTS does not fall back to default hosts', async () => {
  const e = {
    ...env(),
    DEEPSEEK_API_KEY: '',
    MEDIA_ALLOWED_HOSTS: '',
    SOURCES_JSON: JSON.stringify([{
      id: 'library',
      pageHosts: ['media.example.org'],
      pathPattern: '^/title/[a-z0-9-]+/?$',
      mediaHosts: ['cdn.example.org'],
    }]),
  };
  const custom = 'https://media.example.org/title/film-1/';
  const mock = async (url) => {
    if (url === custom) return html('<video src="https://pl.farsiplex.buzz/film.mp4"></video>');
    throw Error('must not probe default host: ' + url);
  };
  assert.equal((await (await run(request(custom), e, mock)).json()).status, 'unavailable');
});
