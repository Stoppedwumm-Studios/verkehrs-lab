import java.util.*;

/** Optional simulation-only escape hatch for persistent vehicle deadlocks. */
final class DeadlockOverride {
 static final double DELAY=60, RADIUS=35, HEIGHT=2.5;
 final Simulation sim; final World w; final DeadlockReport report;
 boolean enabled=false; double nextScan=0; long removed=0, ignoredImpacts=0;
 record Mark(double time,double x,double z){}
 record Zone(double x,double z,double y){}
 final Map<Simulation.Car,Mark> marks=new IdentityHashMap<>();
 final ArrayList<Zone> zones=new ArrayList<>();
 final Map<Long,List<Zone>> tiles=new HashMap<>();
 DeadlockOverride(Simulation sim){this.sim=sim;w=sim.w;report=new DeadlockReport(sim);}
 boolean active(){return enabled&&sim.adaptive.enabled;}
 void configure(boolean on){boolean was=enabled;enabled=on&&sim.adaptive.enabled;if(was==enabled)return;clear();if(was&&!enabled)sim.recovery.configure(sim.recovery.enabled,sim.recovery.delay);}
 void clear(){zones.clear();tiles.clear();marks.clear();report.resetHistory();nextScan=sim.time;removed=ignoredImpacts=0;}
 boolean contains(Zone q,double x,double z,double y){return Math.abs(y-q.y)<HEIGHT&&Math.hypot(x-q.x,z-q.z)<=RADIUS;}
 List<Zone> nearby(double x,double z){return tiles.getOrDefault(Simulation.cell(x,z),List.of());}
 boolean point(double x,double z,double y){if(!active())return false;for(Zone q:nearby(x,z))if(contains(q,x,z,y))return true;return false;}
 boolean node(int u){return point(w.x[u],w.z[u],w.height[u]);}
 boolean same(double x,double z,double y,double xx,double zz,double yy){if(!active())return false;for(Zone q:nearby(x,z))if(contains(q,x,z,y)&&contains(q,xx,zz,yy))return true;return false;}
 boolean same(Simulation.Car a,Simulation.Car b){return same(a.x,a.z,a.y,b.x,b.z,b.y);}
 void mark(double x,double z,double y){if(point(x,z,y))return;Zone q=new Zone(x,z,y);zones.add(q);int x0=(int)Math.floor((x-RADIUS)/32),x1=(int)Math.floor((x+RADIUS)/32),z0=(int)Math.floor((z-RADIUS)/32),z1=(int)Math.floor((z+RADIUS)/32);for(int i=x0;i<=x1;i++)for(int j=z0;j<=z1;j++)tiles.computeIfAbsent(World.key(i,j),k->new ArrayList<>()).add(q);}
 void mark(Simulation.Car c){var a=sim.rules.byCar.get(c.id);if(a!=null&&a.distance()<15&&Math.hypot(c.x-w.x[a.node()],c.z-w.z[a.node()])<15&&Math.abs(c.y-w.height[a.node()])<HEIGHT)mark(w.x[a.node()],w.z[a.node()],w.height[a.node()]);else mark(c.x,c.z,c.y);}
 boolean waiting(Simulation.Car c){return c.v<.8&&!sim.recovery.protectedWait(c)&&!c.status.equals("Railway crossing closed");}
 boolean old(Simulation.Car c){Mark m=marks.get(c);return waiting(c)&&m!=null&&sim.time-m.time>=DELAY;}
 void sample(Simulation.Car c){Mark m=marks.get(c);if(m==null||c.v>=.8||Math.hypot(c.x-m.x,c.z-m.z)>3)marks.put(c,new Mark(sim.time,c.x,c.z));}
 // Follow recorded dependencies, with a close path-leader fallback for queues on bends.
 Simulation.Car dependency(Simulation.Car c,Set<Simulation.Car> live){if(c.wreckAt>=0||c.arrived)return null;var b=c.blocker;if(b!=null&&b!=c&&live.contains(b))return b;var a=sim.roundabouts.leader(c,9);return a==null?null:a.car();}
 void tick(){if(!active()||sim.time<nextScan)return;nextScan=sim.time+1;
  Set<Simulation.Car> live=new HashSet<>(sim.cars);marks.keySet().retainAll(live);for(var c:sim.cars)sample(c);
  Map<Simulation.Car,Simulation.Car> dep=new HashMap<>();Map<Simulation.Car,List<Simulation.Car>> reverse=new HashMap<>();
  for(var c:sim.cars)if(waiting(c)){var b=dependency(c,live);if(b!=null){dep.put(c,b);reverse.computeIfAbsent(b,k->new ArrayList<>()).add(c);}}
  report.sample(live,dep);
  Set<Simulation.Car> done=new HashSet<>(),roots=new LinkedHashSet<>();Map<Simulation.Car,String> reasons=new HashMap<>();
  // Detect persistent wait-for cycles. Ordinary queues ending in a moving or protected car are not deadlocks.
  for(var start:sim.cars){if(!old(start)||done.contains(start))continue;ArrayList<Simulation.Car> chain=new ArrayList<>();Map<Simulation.Car,Integer> seen=new HashMap<>();Simulation.Car c=start;
   while(c!=null&&old(c)&&!done.contains(c)){Integer index=seen.putIfAbsent(c,chain.size());if(index!=null){for(var member:chain.subList(index,chain.size())){roots.add(member);reasons.put(member,"Circular wait-for dependency");}break;}chain.add(c);c=dep.get(c);}
   done.addAll(chain);
  }
  // Persistent terminal blockage: a wreck/arrived/no-route vehicle with a waiting follower,
  // or a stationary queue head with at least two long-waiting upstream cars.
  for(var c:sim.cars)if(old(c)&&!dep.containsKey(c)){
   int followers=agedFollowers(c,reverse,3);boolean terminal=c.wreckAt>=0||c.arrived||c.next<0;
   if(terminal&&followers>=1||!terminal&&c.v<.1&&followers>=2){roots.add(c);reasons.put(c,c.wreckAt>=0?"Wreck blocking queue":c.arrived?"Arrived vehicle blocking queue":c.next<0?"No legal onward route":"Persistent stationary head of queue");}
  }
  // A persistent physical overlap is another deadlock even if no logical blocker was recorded.
  for(var c:sim.cars)if(old(c)&&!point(c.x,c.z,c.y))sim.near(c.x,c.z,5.2,b->{if(b.id>c.id&&old(b)&&!same(c,b)&&JamRecovery.overlap(c,b)){roots.add(c);roots.add(b);reasons.putIfAbsent(c,"Persistent physical overlap");reasons.putIfAbsent(b,"Persistent physical overlap");}});
  if(roots.isEmpty())return;
  // Mark the actual blockage, not the whole queue. Then remove all dependent waiting cars,
  // even those further upstream that have not yet reached the detection threshold.
  Set<Simulation.Car> purge=new HashSet<>(roots);ArrayDeque<Simulation.Car> queue=new ArrayDeque<>(roots);
  while(!queue.isEmpty())for(var c:reverse.getOrDefault(queue.removeFirst(),List.of()))if(purge.add(c))queue.addLast(c);
  report.capture(roots,purge,dep,reasons);
  for(var c:roots)mark(c);
  sim.reservations.entrySet().removeIf(e->purge.contains(e.getValue())||node(e.getKey()));
  sim.rules.grant.entrySet().removeIf(e->purge.contains(e.getValue())||node(e.getKey()));
  for(var c:sim.cars){if(purge.contains(c)){if(c.race)sim.results.put(c.id,"DNF: deadlock override");continue;}if(purge.contains(c.blocker))c.blocker=null;if(purge.contains(c.target)){c.target=null;c.passing=false;}}
  sim.cars.removeIf(purge::contains);marks.keySet().removeAll(purge);report.history.keySet().removeAll(purge);removed+=purge.size();sim.rebuildGrid();
 }
 int agedFollowers(Simulation.Car head,Map<Simulation.Car,List<Simulation.Car>> reverse,int limit){Set<Simulation.Car> seen=new HashSet<>();ArrayDeque<Simulation.Car> q=new ArrayDeque<>();seen.add(head);q.add(head);int count=0;while(!q.isEmpty()&&count<limit)for(var c:reverse.getOrDefault(q.removeFirst(),List.of()))if(old(c)&&seen.add(c)){q.addLast(c);count++;}return count;}
 String snapshot(double x,double z,double radius){StringJoiner out=new StringJoiner(",","[","]");if(active())for(Zone q:zones)if(Math.abs(q.x-x)<=radius+RADIUS&&Math.abs(q.z-z)<=radius+RADIUS)out.add("["+Server.num(q.x)+","+Server.num(q.z)+","+RADIUS+"]");return out.toString();}
}
