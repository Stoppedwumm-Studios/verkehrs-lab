#!/usr/bin/env python3
"""Protocol test double. Not a performance engine; use only for tests."""
import argparse, math, os, socket, struct
from collections import defaultdict
p=argparse.ArgumentParser();p.add_argument('--connect',type=int,required=True);p.add_argument('--threads',type=int);a=p.parse_args()
s=socket.create_connection(('127.0.0.1',a.connect));f=s.makefile('rb');s.sendall(struct.pack('>I',0x564c4331)+bytes.fromhex(os.environ['TRAFFIC_COMPUTE_TOKEN']))
def read(fmt):
    n=struct.calcsize('>'+fmt);b=f.read(n)
    if len(b)!=n:raise EOFError
    return struct.unpack('>'+fmt,b)
def i():return read('I')[0]
def b():return read('B')[0]
assert i()==0x564c4331
class Heap:
    def __init__(self,n,d):self.a=[0]*(n+1);self.pos=[0]*n;self.n=0;self.d=d
    def offer(self,u):
        p=self.pos[u]
        if p==0:self.n+=1;p=self.n;self.a[p]=u;self.pos[u]=p
        while p>1 and self.d[self.a[p//2]]>self.d[u]:self.a[p]=self.a[p//2];self.pos[self.a[p]]=p;p//=2
        self.a[p]=u;self.pos[u]=p
    def pop(self):
        ans=self.a[1];u=self.a[self.n];self.n-=1;self.pos[ans]=0
        if self.n:
            p=1
            while p*2<=self.n:
                c=p*2
                if c<self.n and self.d[self.a[c+1]]<self.d[self.a[c]]:c+=1
                if self.d[u]<=self.d[self.a[c]]:break
                self.a[p]=self.a[c];self.pos[self.a[p]]=p;p=c
            self.a[p]=u;self.pos[u]=p
        return ans
try:
    while True:
        op=b()
        if op==1:
            n,m=i(),i();junction=list(f.read(n));edges=[read('IIfI') for _ in range(m)];inc=[[] for _ in range(n)]
            for k,(u,v,l,speed) in enumerate(edges):inc[v].append(k)
            only,no=({i():{i() for _ in range(i())} for _ in range(i())} for _ in range(2));s.sendall(b'\x01')
        elif op==2:
            race=b()!=0;seeds=[i() for _ in range(i())];d=[math.inf]*n;ne=[-1]*n;go=[-1]*n;h=Heap(n,d)
            def travel(e):
                _,_,l,v=edges[e];sp=min(70,v/3.6*1.65+3) if race else v/3.6;return l/max(1,sp)
            def jcost(u):return 1.5 if junction[u] else 0
            for u in seeds:d[u]=0;go[u]=u;h.offer(u)
            while h.n:
                v=h.pop()
                for e in reversed(inc[v]):
                    u=edges[e][0];q=d[v]+travel(e)+jcost(v)
                    if q<d[u]:d[u]=q;ne[u]=e;go[u]=go[v];h.offer(u)
            out=bytearray(struct.pack('>BI',1,n))
            for e,g,t in zip(ne,go,d):out.extend(struct.pack('>iid',e,g,t))
            if only or no:
                en=[-1]*m;ed=[math.inf]*m;h=Heap(m,ed)
                for e,(_,v,_,_) in enumerate(edges):
                    if d[v]==0:ed[e]=0;h.offer(e)
                while h.n:
                    k=h.pop();u=edges[k][0];cost=travel(k)+jcost(u)
                    for e in reversed(inc[u]):
                        if (e in only and k not in only[e]) or k in no.get(e,()):continue
                        q=ed[k]+cost
                        if q<ed[e]:ed[e]=q;en[e]=k;h.offer(e)
                out.extend(struct.pack('>I',m))
                for e,t in zip(en,ed):out.extend(struct.pack('>id',e,t))
            else:out.extend(struct.pack('>I',0))
            s.sendall(out)
        elif op==3:
            count=i();pos=[read('ddd') for _ in range(count)];grid=defaultdict(list)
            for j,(x,z,y) in enumerate(pos):grid[(math.floor(x/32),math.floor(z/32))].append(j)
            out=bytearray(struct.pack('>BI',1,count))
            for k,(x,z,y) in enumerate(pos):
                row=[]
                for gx in range(math.floor((x-5)/32),math.floor((x+5)/32)+1):
                    for gz in range(math.floor((z-5)/32),math.floor((z+5)/32)+1):
                        for j in grid[gx,gz]:
                            xx,zz,yy=pos[j]
                            if j!=k and abs(x-xx)<5 and abs(z-zz)<5 and abs(y-yy)<=2:row.append(j)
                out.extend(struct.pack('>I',len(row)))
                for j in row:out.extend(struct.pack('>I',j))
            s.sendall(out)
        else:raise ValueError(op)
except (EOFError,BrokenPipeError,ConnectionResetError):pass
