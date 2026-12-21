#!/usr/bin/env python3
"""Sign a declarative source rules payload; keep the private PEM outside the repository."""
import argparse, base64, json, pathlib, subprocess
p=argparse.ArgumentParser()
p.add_argument('payload',type=pathlib.Path)
p.add_argument('private_pem',type=pathlib.Path)
p.add_argument('output',type=pathlib.Path)
a=p.parse_args()
raw=a.payload.read_bytes()
obj=json.loads(raw)
assert set(obj)=={'type','schema','version','maxAttempts','httpCooldownSec','decodeCooldownSec','parserOrder'}
assert obj['type']=='pooyan-source-rules' and obj['schema']==2
assert type(obj['version']) is int and 1<=obj['version']<=2147483647
for k,lo,hi in [('maxAttempts',1,3),('httpCooldownSec',30,180),('decodeCooldownSec',180,900)]:
    assert type(obj[k]) is int and lo<=obj[k]<=hi
assert obj['parserOrder'] in ('html-first','jw-first')
sig=subprocess.check_output(['openssl','dgst','-sha256','-sign',str(a.private_pem)],input=raw)
a.output.write_text(json.dumps({'payload':base64.b64encode(raw).decode(),'signature':base64.b64encode(sig).decode()},separators=(',',':'))+'\n')
