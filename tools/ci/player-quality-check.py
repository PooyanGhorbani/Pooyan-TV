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
    if label == 'play':
        for tag, attrs in doc.tags:
            for key, raw in attrs.items():
                if not raw or not ('.mp4' in raw or 'jwplayer/' in raw or HEIGHT.search(raw) and key.startswith('data-')):
                    continue
                u = urls.urlsplit(raw)
                print('markup',tag,key,'keys',[k for k in attrs if re.fullmatch(r'[-\w]{1,24}', k)],
                    'cdn',u.netloc=='pl.farsiplex.buzz','host',u.netloc=='farsiplex.com',
                    'heights', HEIGHT.findall(u.path),'query keys',
                    [k for k in urls.parse_qs(u.query) if re.fullmatch(r'[a-zA-Z_]{1,18}',k)],'query resolutions',HEIGHT.findall(urls.unquote(u.query)))
        for line in body.splitlines():
            if '.mp4' in line or 'jwplayer/' in line or re.search(r'(?:480|720|1080)p?',line):
                print('markers',re.findall(r'(?:iframe|data-src|jwplayer|src|href|quality|1080|720|480|360|mp4|download|pl\.farsiplex\.buzz|div|class|file|option|span|server|label|button|player|\.m3u8)',line)[:40])
    for m in list(re.finditer(r'\b(?:var|const|let)\s+jw\s*=\s*(?=\{)', body))[:2]:
        try:
            config, size = json.JSONDecoder().raw_decode(body[m.end():])
        except ValueError:
            print('non-JSON config')
            continue
        file=urls.urlsplit(config.get('file',''))
        print('source quality', HEIGHT.findall(file.path[-80:]), 'CDN',file.netloc=='pl.farsiplex.buzz',
              'path label', HEIGHT.sub('#',file.path) in knownPaths)
        knownPaths.add(HEIGHT.sub('#',file.path))


knownPaths=set()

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
        shape('embed', get(op, url[len(SITE):]))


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
