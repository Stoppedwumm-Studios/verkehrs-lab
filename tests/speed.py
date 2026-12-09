"""Check real-time speed presets and paused state on a running test server."""
import json, time, urllib.parse, urllib.request, sys
base=sys.argv[1] if len(sys.argv)>1 else 'http://127.0.0.1:8080'
def command(action,value):
    p=urllib.parse.urlencode(dict(action=action,value=value))
    req=urllib.request.Request(base+'/api/command?'+p,method='POST',headers={'X-Traffic-Client':'traffic-lab'})
    with urllib.request.urlopen(req,timeout=15) as r: return json.load(r)
def snapshot():
    with urllib.request.urlopen(base+'/api/stream?id=speedtest&overview=true&x=0&z=0&r=100000',timeout=15) as r:
        return json.loads(r.readline()[6:])
command('density',140)
command('pause','false')
for rate in (1,2,4,10):
    command('rate',rate)
    time.sleep(1.2)
    a=snapshot(); start=time.monotonic(); time.sleep(1.5); b=snapshot(); elapsed=time.monotonic()-start
    actual=(b['time']-a['time'])/elapsed
    assert b['rate']==rate and b['achievedRate']>0
    assert .8*rate <= actual <= 1.2*rate,(rate,actual)
    print(f'{rate}x target: {actual:.2f}x measured, {b["count"]} cars',flush=True)
command('pause','true'); a=snapshot(); time.sleep(.6); b=snapshot(); assert a['time']==b['time'] and b['paused']; assert a['cars']==b['cars']; print('10x pause: PASS')
command('rate',2); a=snapshot();time.sleep(.4);b=snapshot();assert a['time']==b['time'] and b['rate']==2;print('Change speed while paused: PASS')
command('pause','false'); time.sleep(.55); c=snapshot(); assert .7<c['time']-b['time']<1.6;print('Resume at 2x without catch-up: PASS')
command('rate',1)
