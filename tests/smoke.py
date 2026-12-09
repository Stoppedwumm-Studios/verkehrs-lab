"""Run against a fresh server with the included Vechta world."""
import json, urllib.request, urllib.parse, time, sys
base=sys.argv[1] if len(sys.argv)>1 else 'http://127.0.0.1:8080'
def get(path,params=None,post=False):
    url=base+path+'?'+urllib.parse.urlencode(params or {})
    req=urllib.request.Request(url,method='POST' if post else 'GET',headers={'X-Traffic-Client':'traffic-lab'} if post else {})
    with urllib.request.urlopen(req,timeout=60) as r: return json.load(r)
def cmd(action,**p):return get('/api/command',dict(action=action,**p),True)
def snapshot():
    with urllib.request.urlopen(base+'/api/stream?id=smoke&overview=true&x=-51000&z=-7000&r=100000',timeout=30) as r:
        return json.loads(r.readline()[6:])
m=get('/api/meta');assert m['loaded'];p=next(a for a in m['towns'] if a[0].startswith('Lohne ('))
tile=get('/api/tile',dict(v=m['version'],x=int(p[1]//1000),z=int(p[2]//1000)));assert tile['roads'] and tile['features'];print('Tile:',len(tile['roads']),'roads;',len(tile['features']),'features')
assert get('/api/search',{'q':'Bahnhofstraße Lohne'});print('Address search: PASS')
cmd('pause',value='true');before=snapshot();assert before['count']>0
cmd('race',label=p[0],x=p[1],z=p[2]);after=snapshot();assert after['racing'] and after['runners']>0;assert [a[:7] for a in before['cars']]==[a[:7] for a in after['cars']];print('Race assignment without teleportation: PASS')
cmd('release');assert snapshot()['mode']=='Regional AI';print('Release: PASS')
cmd('spawn',label=p[0],x=p[1],z=p[2]);start=snapshot()['player'];assert start
cmd('keys',value='87');cmd('pause',value='false');time.sleep(.7);moved=snapshot()['player'];cmd('keys',value='');assert moved[4]>0 and moved[:2]!=start[:2];print('Server-authoritative manual driving: PASS')
cmd('exit');cmd('pause',value='false');print('PASS')
