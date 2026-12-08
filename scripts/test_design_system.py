"""Static design contract; no account/network required."""
from pathlib import Path
from html.parser import HTMLParser
root=Path(__file__).resolve().parents[1]
css=(root/'frontend/css/tokens.css').read_text()
style=(root/'frontend/css/style.css').read_text()
html=(root/'frontend/index.html').read_text()
def contrast(a,b):
 def lum(h):
  rgb=[int(h[i:i+2],16)/255 for i in (1,3,5)]
  return sum(w*(x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4) for w,x in zip((.2126,.7152,.0722),rgb))
 x,y=sorted([lum(a),lum(b)])
 return (y+.05)/(x+.05)
for name,fg,bg in [('light text','#18212E','#FFFFFF'),('light muted','#475569','#F4F5F7'),('dark text','#F1F3F6','#1C2027'),('dark muted','#BAC3D0','#111317'),('action','#FFFFFF','#1D4ED8'),('light positive','#166534','#FFFFFF'),('light negative','#B91C1C','#FFFFFF'),('dark positive','#86EFAC','#1C2027'),('dark negative','#FCA5A5','#1C2027')]:
 assert contrast(fg,bg)>=4.5,name
 assert fg.lower() in css.lower() and bg.lower() in css.lower(),name
class Check(HTMLParser):
 def __init__(self):
  super().__init__();self.ids=[];self.targets=[];self.icons=0;self.labels=[]
 def handle_starttag(self,tag,attrs):
  a=dict(attrs)
  if 'id' in a:self.ids.append(a['id'])
  if tag=='button' and 'menu-item' in a.get('class','').split(): self.targets.append(a['data-target'])
  if tag=='svg' and a.get('class')=='ds-icon':
   assert a.get('aria-hidden')=='true';self.icons+=1
  if tag=='label' and 'for' in a:self.labels.append(a['for'])
p=Check();p.feed(html)
assert len(p.targets)==12 and p.icons==12
assert all(t in p.ids for t in p.targets)
assert len(p.ids)==len(set(p.ids))
assert all(i in p.labels for i in ['login-email','login-password','reg-name','reg-email','reg-password','forgot-email'])
assert '[hidden]{display:none!important}' in style
assert '@import url("./tokens.css")' in style
assert 'css/components.css' in html
assert (root/'VERSION').read_text().strip()=='1.1.4'
print('PASS: contrast, navigation, IDs, labels, tokens and candidate version')

assert contrast('#64748b','#ffffff')>=3
assert contrast('#8794a5','#1c2027')>=3
assert 'css/auth.css' in html
assert 'id="auth-heading"' in html
assert html.count('data-password-target=')==2
assert all(x in p.ids for x in ['auth-heading','reg-password-hint'])
assert 'autocomplete="current-password"' in html and 'autocomplete="new-password"' in html
print('PASS: phase 2 authentication structure and field contrast')

assert all(x in p.ids for x in ['payments-panel','payments-paid','payments-pending','payments-progress','payments-paid-list','payments-pending-list'])

import json
vercel=json.loads((root/'frontend/vercel.json').read_text())
web_version=json.loads((root/'frontend/version.json').read_text())['version']
assert web_version==(root/'VERSION').read_text().strip()
assert f'<title>Financeiro PRO {web_version}</title>' in html
assert vercel['git']['deploymentEnabled']['feature/financeiro-unificado'] is True
assert vercel['git']['deploymentEnabled']['**'] is False
assert 'VERCEL_GIT_PREVIOUS_SHA' in vercel['ignoreCommand']
assert any(x['source']=='/version.json' and any(h['key']=='Cache-Control' and 'no-store' in h['value'] for h in x['headers']) for x in vercel['headers'])
assert vercel['buildCommand']=='node scripts/validate-web.mjs && node scripts/build-static.mjs'
assert vercel['framework'] is None
assert vercel['outputDirectory']=='public'
assert (root/'frontend/scripts/build-static.mjs').is_file()
assert len(vercel['buildCommand'])<=256
assert len(vercel['ignoreCommand'])<=256
assert (root/'frontend/scripts/validate-web.mjs').is_file()
print('PASS: Vercel deployment settings and version consistency')
