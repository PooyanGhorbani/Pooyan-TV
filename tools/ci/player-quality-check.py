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


def assess(op,url,ref,src):
    req=web.Request(url,headers={'Referer':ref,'Cache-Control':'no-cache','Pragma':'no-cache'})
    with op.open(req,timeout=10) as r:
        html=r.read(1000000).decode('utf-8','replace')
        cache=r.headers.get('CF-Cache-Status')
        m=re.search(r'\b(?:var|const|let)\s+jw\s*=\s*(?=\{)',html)
        if not m:
            print('source no public config')
            return None
        config,_=json.JSONDecoder().raw_decode(html[m.end():])
        uri=urls.urlsplit(config.get('file',''))
        print('source',HEIGHT.findall(src.path),'received',HEIGHT.findall(uri.path),'same path',src.path==uri.path,
              'approved host',uri.netloc=='pl.farsiplex.buzz','cache',cache if cache in ('MISS','HIT','DYNAMIC') else 'other')
        return uri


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
    req=web.Request(SITE+'/play/',data=urls.urlencode({'id':field['value']}).encode(),headers={'Origin':SITE,'Referer':SITE+path})
    with op.open(req,timeout=10) as r:
        play=r.read(1800000).decode('utf-8','replace')
        ref=r.geturl()
    for part in re.findall(r'<li[^>]*class=["\x27][^"\x27]*player_option[^>]*>(.*?)</li>',play,re.I|re.S)[:5]:
        text=re.sub('<[^>]+>',' ',part)
        print('source options',re.findall(r'480p?|720p?|1080p?|VIP|HD|Premium|Free|Login|Subscri\w+|Sign in|دسترسی|اشتراک|ورود',text,re.I))
    frames = [urls.urljoin(SITE, f.get('src') or f.get('data-src') or '') for f in Elements(play).find('iframe')]
    approved = [u for u in frames if re.fullmatch(r'https://farsiplex\.com/jwplayer/?(?:\?.*)?', u)]
    print(label, 'published players', len(approved), 'distinct',len(set(approved)))
    for url in list(dict.fromkeys(approved))[:4]:
        params=urls.parse_qs(urls.urlsplit(url).query)
        src=params.get('source',[''])[0]
        if params.get('type')==['mp4'] and params.get('id')==[field['value']]:
            u=urls.urlsplit(src)
            if set(params)!={'id','source','type'} or u.query or u.netloc!='cdn2.farsiland.com':
                continue
            actual=assess(op,url,ref,u)
            if actual and u.path!=actual.path:
                # An unsigned, public player document can be stale. Request a fresh copy once.
                # Never alter a media address or a signed query.
                import time
                print('source refresh follows')
                assess(op,url+'&_='+str(int(time.time()*1000)),ref,u)


for label in ['movie', 'episode']:
    try:
        path = '/movie/khaneye-arousak/' if label == 'movie' else '/episode/meymoone-mast-ep01/'
        if path:
            sample(label, path)
        else:
            print(label, 'not found in catalog')
    except Exception as e:
        print(label, type(e).__name__, getattr(e, 'code', 0))
