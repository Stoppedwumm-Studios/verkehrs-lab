import java.util.*;

/** Detect stationary wait-for chains and cycles. Runs on simulation time, never wall time. */
final class JamRecovery {
 final Simulation sim; final World w;
 boolean enabled=true; double delay=90,nextScan=0; int recovered=0,lastId=-1; String lastReason="None";
 JamRecovery(Simulation sim){this.sim=sim;w=sim.w;}
 void configure(boolean on,double seconds){enabled=on;delay=Simulation.clamp(seconds,30,600);nextScan=sim.time;for(var c:sim.cars)c.stationarySince=-1;}
 void sample(Simulation.Car c){if(c.stationarySince<0||c.v>.8||Math.hypot(c.x-c.stationaryX,c.z-c.stationaryZ)>3){c.stationarySince=sim.time;c.stationaryX=c.x;c.stationaryZ=c.z;}}
 boolean old(Simulation.Car c){return c.stationarySince>=0&&sim.time-c.stationarySince>=delay&&c.v<.5;}
 boolean protectedWait(Simulation.Car c){return c.wreckAt<0&&!c.arrived&&(c.recoveryProtected||c.status.equals("Traffic signal")||c.status.equals("STOP")||c.status.equals("Yielding to crossing")||c.status.equals("Following cyclist")||c.status.equals("Pedestrian ahead"));}
 void tick(){if(!enabled||sim.time<nextScan)return;nextScan=sim.time+1;for(var c:sim.cars)sample(c);Set<Simulation.Car> live=new HashSet<>(sim.cars),done=new HashSet<>();Map<Simulation.Car,String> culprits=new LinkedHashMap<>();
  for(var start:sim.cars){if(!old(start)||done.contains(start)||protectedWait(start))continue;ArrayList<Simulation.Car> chain=new ArrayList<>();Map<Simulation.Car,Integer> visited=new HashMap<>();Simulation.Car c=start;
   while(c!=null&&live.contains(c)&&old(c)&&!protectedWait(c)){
    Integer cycle=visited.get(c);if(cycle!=null){Simulation.Car victim=chain.subList(cycle,chain.size()).stream().min(Comparator.comparingInt(a->a.id)).orElseThrow();culprits.putIfAbsent(victim,"Circular traffic deadlock");break;}
    if(done.contains(c)&&!chain.isEmpty())break;visited.put(c,chain.size());chain.add(c);
    Simulation.Car blocker=c.wreckAt>=0||c.arrived?null:c.blocker;
    if(blocker==null){boolean terminal=c.wreckAt>=0||c.arrived||c.next<0;boolean stalled=!terminal&&c.status.equals("Approaching junction");if(chain.size()>1&&(terminal||stalled||c.v<.1)||c.next<0&&!c.arrived&&c.wreckAt<0)culprits.putIfAbsent(c,c.wreckAt>=0?"Wreck blocking traffic":c.arrived?"Arrived car blocking traffic":c.next<0?"No legal onward route":"Stationary head of queue");break;}
    c=blocker;
   }
   // Only mark chains with a known terminal outcome; a follower can still establish a culprit
   // when the head was visited first without a follower.
   if(chain.size()>1)done.addAll(chain);
  }
  // A physical overlap is not a legitimate red-light queue. Recover one car even
  // when both cars report a protected wait and the logical blocker chain is hidden.
  // Use shrunken oriented body rectangles, not centre-distance alone.
  if(culprits.isEmpty())outer:for(var a:sim.cars){if(!old(a))continue;Simulation.Car[] hit={null};sim.near(a.x,a.z,5.2,b->{if(b.id>a.id&&old(b)&&overlap(a,b)&&(hit[0]==null||b.id<hit[0].id))hit[0]=b;});if(hit[0]!=null){var b=hit[0];var victim=a.wreckAt>=0?a:b.wreckAt>=0?b:a.damage>b.damage?a:b.damage>a.damage?b:a;culprits.put(victim,"Persistent physical vehicle overlap");break outer;}}
  if(culprits.isEmpty())return;int budget=3;for(var entry:culprits.entrySet()){if(budget<=0)break;if(respawn(entry.getKey(),entry.getValue()))budget--;}
 }
 static boolean overlap(Simulation.Car a,Simulation.Car b){if(Math.abs(a.y-b.y)>1.8)return false;double dx=b.x-a.x,dz=b.z-a.z;double ah=a.heading,bh=b.heading;for(double axis:new double[]{ah,ah+Math.PI/2,bh,bh+Math.PI/2}){double gap=Math.abs(dx*Math.cos(axis)+dz*Math.sin(axis));double ra=1.85*Math.abs(Math.cos(axis-ah))+.78*Math.abs(Math.sin(axis-ah)),rb=1.85*Math.abs(Math.cos(axis-bh))+.78*Math.abs(Math.sin(axis-bh));if(gap>=ra+rb)return false;}return true;}
 boolean respawn(Simulation.Car c,String reason){boolean racer=c.race;Routing.Field field=racer||c.arrived?null:c.field;Simulation.Car candidate=new Simulation.Car();candidate.id=c.id;candidate.field=field;candidate.reckless=!racer&&!c.arrived&&c.reckless;candidate.pace=c.pace;
  // Select a clear road far enough away from this blockage, keeping any unfinished destination.
  for(int tries=0;tries<160;tries++){int e=sim.spawnEdges[sim.rng.nextInt(sim.spawnEdges.length)];if(w.len[e]<18||field!=null&&!Double.isFinite(field.remainingFrom(e)))continue;if(field!=null&&field.local()&&tries<120&&!field.inside(w,w.a[e]))continue;candidate.e=e;candidate.p=w.len[e]*.5;candidate.lateral=w.offset(e);candidate.next=sim.choose(candidate);if(candidate.next<0)continue;sim.position(candidate);if(Math.hypot(candidate.x-c.x,candidate.z-c.z)<150||sim.occupied(candidate.x,candidate.z,candidate.y,12,c)||sim.buildingAt(candidate.x,candidate.z,candidate.y,1.3)||sim.active.manualBlocked(candidate.x,candidate.z,candidate.x,candidate.z,candidate.y))continue;var player=sim.player;if(player.spawned&&Math.abs(player.y-candidate.y)<2.3&&Math.hypot(player.x-candidate.x,player.z-candidate.z)<25)continue;
   if(racer)sim.results.put(c.id,"DNF: traffic deadlock");sim.reservations.values().removeIf(owner->owner==c);for(var other:sim.cars){if(other.blocker==c){other.blocker=null;other.stationarySince=-1;}if(other.target==c){other.target=null;other.passing=false;}}
   c.e=e;c.next=candidate.next;c.p=candidate.p;c.lateral=candidate.lateral;c.field=field;c.v=c.acc=c.damage=c.hold=c.waitTime=c.lastControlDistance=0;c.stopNode=-1;c.lastControl=c.indicator=0;c.wreckAt=-1;c.arrived=false;c.race=false;c.reckless=candidate.reckless;c.finished=false;c.passing=false;c.target=null;c.blocker=null;c.recoveryProtected=false;c.stationarySince=-1;c.adaptiveNextCheck=0;c.status="Recovered: "+reason;c.respawns++;sim.position(c);sim.rebuildGrid();recovered++;lastId=c.id;lastReason=reason;return true;
  }return false;
 }
}
