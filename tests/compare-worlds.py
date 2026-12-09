#!/usr/bin/env python3
"""Compare Java and Rust TRJ1 outputs. Ignores timestamp/order in metadata,
restriction line order, and tiny float rounding differences in text/scenery."""
import argparse, math, struct, pathlib, itertools
p=argparse.ArgumentParser();p.add_argument('java');p.add_argument('rust');args=p.parse_args();a,b=map(pathlib.Path,(args.java,args.rust))
def close(x,y):return math.isclose(x,y,rel_tol=0,abs_tol=max(.035,abs(x)*1.3e-7))
def props(d):return dict(x.split('=',1) for x in (d/'world.properties').read_text().splitlines() if x and not x.startswith('#'))
pa,pb=props(a),props(b)
for k in ('format','nodes','edges','osmNodes','buildings','areas'):assert pa[k]==pb[k],(k,pa[k],pb[k])
for n in ('nodes.bin','edges.bin','active-nodes.bin','active-edges.bin','names.txt'):
    x,y=(d/n for d in (a,b));assert x.read_bytes()==y.read_bytes(),f'{n}: differs';print(n, 'identical')
for n in ('addresses.tsv','towns.tsv'):
    with (a/n).open() as x,(b/n).open() as y:
        count=0
        for i,(l,r) in enumerate(itertools.zip_longest(x,y),1):
            assert l is not None and r is not None,(n,i,'row count')
            l,r=l.rstrip('\n').split('\t'),r.rstrip('\n').split('\t');assert l[0]==r[0] and l[3:]==r[3:] and close(float(l[1]),float(r[1])) and close(float(l[2]),float(r[2])),(n,i,l,r)
            count+=1
    print(n,count,'equivalent rows')
assert set((a/'restrictions.tsv').read_text().splitlines())==set((b/'restrictions.tsv').read_text().splitlines()),'turn restrictions differ'
print('turn restrictions equivalent')
def features(path):
    with path.open('rb') as f:
        while k:=f.read(1):
            t=k[0];fmt={2:'>ff',3:'>ffffB',4:'>ffffff'}[t];v=struct.unpack(fmt,f.read(struct.calcsize(fmt)));yield t,v
at={p.name for p in (a/'tiles').glob('*.bin')};bt={p.name for p in (b/'tiles').glob('*.bin')};assert at==bt,('tile filenames differ',len(at-bt),len(bt-at))
for n in sorted(at):
    for i,(x,y) in enumerate(itertools.zip_longest(features(a/'tiles'/n),features(b/'tiles'/n)),1):
        assert x is not None and y is not None and x[0]==y[0] and all(close(u,v) for u,v in zip(x[1],y[1])),(n,i,x,y)
print(len(at),'scenery tiles equivalent');print('TRJ1 comparison PASS')
