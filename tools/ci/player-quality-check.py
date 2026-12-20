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


class NoRedirect(web.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def media(raw):
    import ipaddress
    import socket
    u=urls.urlsplit(raw)
    if u.scheme!='https' or u.netloc!='cdn2.farsiland.com' or not re.fullmatch(r'/(?:movies|series)/[a-zA-Z0-9._/-]+\.mp4',u.path) or '..' in u.path:
        print('source outside allowed site')
        return
    try:
        if not all(ipaddress.ip_address(a[4][0]).is_global for a in socket.getaddrinfo(u.netloc,443)):
            print('source private address')
            return
        req=web.Request(raw,headers={'Range':'bytes=0-4095', 'Referer':SITE+'/', 'Accept-Encoding':'identity'})
        with web.build_opener(NoRedirect).open(req,timeout=10) as r:
            part=r.read(4096)
            total=r.headers.get('Content-Range','').split('/')[-1] or r.headers.get('Content-Length','')
            print('source check',HEIGHT.findall(u.path),r.status,'mp4',part[4:8]==b'ftyp',
                  'size',int(total) if total.isdecimal() else 0)
    except web.HTTPError as e:
        target=urls.urlsplit(e.headers.get('Location',''))
        print('source check',HEIGHT.findall(u.path),e.code,'redirect to known player',
              target.netloc in ['pl.farsiplex.buzz','pl.farsiland.buzz','cdn2.farsiland.com'],
              'quality',HEIGHT.findall(target.path),'host',target.netloc if re.fullmatch('[a-z0-9.-]{1,60}',target.netloc) else '-')
    except Exception as e:
        print('source check',HEIGHT.findall(u.path),type(e).__name__,type(getattr(e,'reason',None)).__name__)


def sample(label, path):
    op = session()
    page = get(op, path)
    doc = Elements(page)
    forms = [d for d in doc.find('form') if (d.get('id') or '').startswith('watch-')
             and urls.urljoin(SITE, d.get('action') or '') == SITE+'/play/']
    print(label, 'watch forms', len(forms))
    if not forms:
        return
    form = re.search(r'<form\b[^>]*\bid=["\']'+re.escape(forms[0]['id'])+r'["\'][^>]*>(.*?)</form>', page, re.S|re.I)
    if not form:
        return
    field = next(i for i in Elements(form[1]).find('input') if i.get('name') == 'id')
    if not re.fullmatch('[0-9]{1,9}', field['value']):
        return
    play = get(op, '/play/', urls.urlencode({'id':field['value']}).encode(), SITE+path)
    frames = [urls.urljoin(SITE, f.get('src') or f.get('data-src') or '') for f in Elements(play).find('iframe')]
    approved = [u for u in frames if re.fullmatch(r'https://farsiplex\.com/jwplayer/?(?:\?.*)?', u)]
    print(label, 'published players', len(approved), 'distinct',len(set(approved)))
    for url in list(dict.fromkeys(approved))[:4]:
        params=urls.parse_qs(urls.urlsplit(url).query)
        src=params.get('source',[''])[0]
        if params.get('type')==['mp4'] and params.get('id')==[field['value']]:
            media(src)


for label in ['movie', 'episode']:
    try:
        path = '/movie/khaneye-arousak/' if label == 'movie' else '/episode/meymoone-mast-ep01/'
        if path:
            sample(label, path)
        else:
            print(label, 'not found in catalog')
    except Exception as e:
        print(label, type(e).__name__, getattr(e, 'code', 0))
