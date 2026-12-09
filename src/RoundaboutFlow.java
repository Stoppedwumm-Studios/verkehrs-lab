/** Longitudinal spacing on the tiny directed edges of a mapped roundabout. */
final class RoundaboutFlow {
 static final double CIRCULATING_CLEARANCE=6.0, ENTRY_CLEARANCE=13.0;
 final Simulation sim; final World w;
 RoundaboutFlow(Simulation sim){this.sim=sim;w=sim.w;}
 boolean ring(int e){return e>=0&&TrafficRules.round(w,e);}
 boolean relevant(Simulation.Car c,TrafficRules.Approach a){return ring(c.e)||ring(c.next)||a!=null&&ring(a.out());}
 // The first transition is the car's actual chosen turn. On subsequent ring
 // segments use its legal routed turn or the unique circulating continuation.
 int next(Simulation.Car c,int e){
  if(e==c.e)return w.legalTurn(e,c.next)?c.next:-1;
  if(c.field!=null){int k=c.field.nextFor(e);if(k>=0&&w.legalTurn(e,k))return k;}
  if(ring(e)){int found=ringNext(e);if(found>=0)return found;}
  return sim.rules.continuation(c,e);
 }
 int ringNext(int e){int found=-1;for(int k=w.head[w.b[e]];k>=0;k=w.next[k])if(ring(k)&&w.legalTurn(e,k)){if(found>=0)return -1;found=k;}return found;}
 record Ahead(Simulation.Car car,double distance){}
 Ahead ahead(Simulation.Car c,int first,double start,double limit,boolean ringOnly){
  if(first<0)return null;double traversed=-start;int e=first;
  for(int n=0;n<80&&e>=0&&traversed<limit;n++){
   if(ringOnly&&!ring(e))break;
   final int k=e;final double base=traversed;
   final double from=Math.max(0,-base),to=Math.min(w.len[k],limit-base);
   if(to>=from){
    final double mid=(from+to)*.5,t=mid/w.len[k];
    final double xx=w.x[w.a[k]]+(w.x[w.b[k]]-w.x[w.a[k]])*t,zz=w.z[w.a[k]]+(w.z[w.b[k]]-w.z[w.a[k]])*t;
    Simulation.Car[] best={null};double[] dist={limit};
    sim.near(xx,zz,(to-from)*.5+8,o->{if(o==c||sim.deadlocks.same(c,o)||o.e!=k||Math.abs(o.y-w.y(k,o.p))>2||Math.abs(o.lateral-w.offset(k))>2.1)return;double d=base+o.p;if(d>=0&&d<=dist[0]&&(best[0]==null||d<dist[0]||o.id<best[0].id)){best[0]=o;dist[0]=d;}});
    if(best[0]!=null)return new Ahead(best[0],dist[0]);
   }
   traversed+=w.len[e];int onward=ringOnly?ringNext(e):next(c,e);if(onward<0||onward==e||onward==first||w.b[onward]==w.a[e])break;e=onward;
  }return null;
 }
 Ahead leader(Simulation.Car c,double limit){return ahead(c,c.e,c.p,limit,false);}
 // Only apply the smaller gap to cars ALREADY circulating and continuing on
 // the ring. Entrants must leave more room; actual exits keep the usual gate.
 Simulation.Car ringExitBlocker(TrafficRules.Approach a){
  if(!ring(a.out()))return null;
  boolean circulating=ring(a.in());double limit=circulating?CIRCULATING_CLEARANCE:ENTRY_CLEARANCE;
  Ahead lead=ahead(a.car(),a.out(),0,limit,true);if(lead!=null)return lead.car();
  // In adaptive mode a routed car must not enter a ring only to queue on it
  // for a congested exit. Check its route before it joins the roundabout.
  if(!circulating&&sim.adaptive.applies(a.car()))return downstreamExitBlocker(a);
  return null;
 }
 Simulation.Car downstreamExitBlocker(TrafficRules.Approach a){
  var c=a.car();if(c.field==null||c.field.local())return null;
  int first=a.out(),e=first;double length=0;
  for(int n=0;n<128&&ring(e)&&length<250;n++){
   length+=w.len[e];int k=c.field.nextFor(e);if(k<0||!w.legalTurn(e,k)||k==first)return null;
   if(!ring(k)){
    Ahead q=ahead(c,k,0,18,false);
    if(q!=null&&q.distance()+Math.max(0,q.car().v)*2<15)return q.car();
    return null;
   }
   e=k;
  }
  return null;
 }
}
