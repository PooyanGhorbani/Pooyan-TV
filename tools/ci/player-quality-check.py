"""Public player quality diagnostics. Only counts, field types and resolution numbers are reported."""
import http.cookiejar
import json
import re
import urllib.parse as urls
import urllib.request as web
from html.parser import HTMLParser

SITE = 'https://farsiplex.com'
HEIGHT = re.compile(r'(?<!\d)(?:2160|1440|1080|720|576|480|360|240)(?!\d)')


class Elements(HTMLParser):
    def __init__(self, source):
        super().__init__()
        self.tags = []
        self.feed(source)

    def handle_starttag(self, tag, attrs):
        self.tags.append((tag, dict(attrs)))

    def find(self, tag):
        return [v for k, v in self.tags if k == tag]


class Redirect(web.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, hdrs, new):
        if not re.fullmatch(r'https://farsiplex\.com/(?:play|player|play-[a-z-]+|jwplayer)/?(?:\?.*)?', new):
            raise ValueError('Skipped redirect')
        return super().redirect_request(req, fp, code, msg, hdrs, new)


def session():
    opener = web.build_opener(web.HTTPCookieProcessor(http.cookiejar.CookieJar()), Redirect)
    opener.addheaders = [('User-Agent', 'PooyanTV/0.9.2 (Android TV; public catalog client)')]
    return opener


def get(opener, path, body=None, ref=SITE + '/'):
    req = web.Request(SITE + path, data=body, headers={'Referer': ref})
    if body is not None:
        req.add_header('Origin', SITE)
    with opener.open(req, timeout=10) as r:
        return r.read(1800000).decode('utf-8', 'replace')


def shape(label, body):
    doc = Elements(body)
    print(label, 'heights', sorted(set(HEIGHT.findall(body))), 'MP4 refs', body.count('.mp4'),
          'frames', len(doc.find('iframe')), 'data', sorted(set(
              k for _, d in doc.tags for k in d if re.fullmatch(r'data-(?:quality|level|height|res|src|file)[0-9]*', k))))
    for m in list(re.finditer(r'\b(?:var|const|let)\s+jw\s*=\s*(?=\{)', body))[:2]:
        try:
            config, size = json.JSONDecoder().raw_decode(body[m.end():])
        except ValueError:
            print('non-JSON config')
            continue
        for k in ('file','file2'):
            raw=config.get(k,'')
            describe(k,raw)
        js = ' '.join(x for x in body.splitlines() if 'jw.' in x or 'location.' in x)
        print('markers',sorted(set(re.findall(r'(?:URLSearchParams|[Pp]arameter|location.search|jw.file2?|location.href|source|[Rr]eplace|getQuery|[Pp]aram|decodeURIComponent|[Ss]ource)',js))))


def describe(k,raw):
    u=urls.urlsplit(raw)
    host = u.hostname or 'relative'
    if not re.fullmatch(r'[a-z0-9.-]{1,60}',host):
        return
    print('source',k, 'host',host, 'https',u.scheme=='https', 'path components', len(u.path.split('/')),
          'location', [part for part in ('movies','series','480','720','1080','.new.','.mp4') if part in u.path],
          'query fields', [n for n in ('md5','expires','token','key') if n in urls.parse_qs(u.query)],
          'match group',group(raw,links),'base group',group(HEIGHT.sub('#', u.path),paths))


def group(v,items):
    if v not in items:items.append(v)
    return items.index(v)+1


links,paths=[],[]

def sample(label, path):
    op = session()
    page = get(op, path)
    doc = Elements(page)
    forms = [d for d in doc.find('form') if (d.get('id') or '').startswith('watch-')
             and urls.urljoin(SITE, d.get('action') or '') == SITE+'/play/']
    print(label, 'watch forms', len(forms))
    shape('detail', page)
    if not forms:
        return
    form = re.search(r'<form\b[^>]*\bid=["\']'+re.escape(forms[0]['id'])+r'["\'][^>]*>(.*?)</form>', page, re.S|re.I)
    if not form:
        return
    field = next(i for i in Elements(form[1]).find('input') if i.get('name') == 'id')
    if not re.fullmatch('[0-9]{1,9}', field['value']):
        return
    play = get(op, '/play/', urls.urlencode({'id':field['value']}).encode(), SITE+path)
    shape('play', play)
    frames = [urls.urljoin(SITE, f.get('src') or f.get('data-src') or '') for f in Elements(play).find('iframe')]
    approved = [u for u in frames if re.fullmatch(r'https://farsiplex\.com/jwplayer/?(?:\?.*)?', u)]
    print(label, 'published players', len(approved), 'distinct',len(set(approved)))
    for url in list(dict.fromkeys(approved))[:4]:
        params=urls.parse_qs(urls.urlsplit(url).query)
        src=params.get('source',[''])[0]
        describe('iframe',src)
        print('source type',params.get('type')==['mp4'],'id matches',params.get('id')==[field['value']])
        req=web.Request(url,headers={'Referer':SITE+'/'})
        with op.open(req,timeout=10) as r:
            print('source cache',[(h,r.headers.get(h)) for h in ('Age','CF-Cache-Status','X-Cache','X-LiteSpeed-Cache') if r.headers.get(h,'') in ['HIT','MISS','hit','miss','BYPASS','DYNAMIC'] or r.headers.get(h,'').isdigit()])
            shape('embed',r.read(1000000).decode('utf-8','replace'))


def movie():
    for path in ['/movie/', '/?s=Khaneye+Arousak', '/?s='+urls.quote('خانه عروسک')]:
        for tag in Elements(get(session(), path)).find('a'):
            p = urls.urlsplit(urls.urljoin(SITE, tag.get('href') or ''))
            if p.netloc == 'farsiplex.com' and re.fullmatch(r'/movie/kh[a-z-]*ar(?:oo|ou|u)sak[a-z0-9-]*/?', p.path):
                print('matched movie', p.path)
                return p.path
    return ''


for label in ['movie', 'episode']:
    try:
        path = movie() if label == 'movie' else '/episode/meymoone-mast-ep01/'
        if path:
            sample(label, path)
        else:
            print(label, 'not found in catalog')
    except Exception as e:
        print(label, type(e).__name__, getattr(e, 'code', 0))
