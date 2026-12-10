import java.util.*;

/** Optional, local congestion feedback. No extra full-world graph or per-car Dijkstra. */
final class AdaptiveTraffic {
 final Simulation sim; final World w;
 private static final double LOOK=100, COOLDOWN=10, MIN_GAIN=3;
 final Map<Integer,Double> pressure=new HashMap<>();
 final Map<Integer,Integer> intents=new HashMap<>();
 boolean enabled=false; long reroutes=0; int blocked=0;
 AdaptiveTraffic(Simulation sim){this.sim=sim;w=sim.w;}
 void configure(boolean on){enabled=on;if(!on)sim.deadlocks.configure(false);pressure.clear();intents.clear();blocked=0;for(var c:sim.cars)c.adaptiveNextCheck=0;if(on)refresh();}
 boolean applies(Simulation.Car c){return enabled&&!c.reckless&&!c.race&&!c.arrived&&c.wreckAt<0;}
 void refresh(){pressure.clear();intents.clear();blocked=0;for(var c:sim.cars){double weight=c.wreckAt>=0||c.arrived?8:c.v<1?3:c.v<4?1.5:.65;pressure.merge(c.e,weight,Double::sum);if(c.next>=0&&!c.arrived&&c.wreckAt<0&&w.len[c.e]-c.p<80)intents.merge(c.next,1,Integer::sum);}}
 int continuation(Simulation.Car c,int edge){return sim.rules.continuation(c,edge);}
 // Avoid penalizing only the tiny first OSM segment at a turn. Follow unambiguous connectors.
 double congestion(Simulation.Car c,int edge){double cost=0,dist=0;int e=edge;for(int n=0;n<24&&e>=0&&dist<LOOK;n++){double weight=pressure.getOrDefault(e,0.0);int planned=intents.getOrDefault(e,0);if(e==c.next&&w.len[c.e]-c.p<80)planned=Math.max(0,planned-1);double lanes=Math.max(1,(w.flags[e]&1)!=0?w.lanes[e]:w.lanes[e]/2);double length=Math.max(12,Math.min(w.len[e],LOOK));cost+=(weight*4+planned*2.5)/lanes*Math.min(1,35/length);dist+=w.len[e];if(w.junction(w.b[e]))break;int k=continuation(c,e);if(k==e)break;e=k;}return cost;}
 // Residential/service access must not become a through-traffic bypass merely because it is empty.
 boolean roaming(Simulation.Car c){return c.field==null||c.field.local()&&c.field.inside(w,w.b[c.e]);}
 boolean regularAlternative(Simulation.Car c,int e){if(w.type[e]>=4||w.b[e]==w.a[c.e]||!w.legalTurn(c.e,e)||w.head[w.b[e]]<0)return false;var f=c.field;return f==null||f.local()&&f.inside(w,w.b[c.e])&&f.inside(w,w.b[e])&&f.goals()[w.b[e]]>=0;}
 boolean serviceShortcut(Simulation.Car c,int out){if(!applies(c)||w.type[c.e]>=4||w.type[out]<4||!roaming(c))return false;for(int e=w.head[w.b[c.e]];e>=0;e=w.next[e])if(regularAlternative(c,e))return true;return false;}
 double roamingPenalty(Simulation.Car c,int out){return serviceShortcut(c,out)?20:0;}
 double routeCost(Simulation.Car c,int out){return w.len[out]/Math.max(1,w.speed[out]/3.6)+(w.junction(w.a[out])?1.5:0)+c.field.remainingFrom(out);}
 boolean legalAlternative(Simulation.Car c,int e,int preferred){if(!w.legalTurn(c.e,e)||w.b[e]==w.a[c.e]||w.head[w.b[e]]<0)return false;var f=c.field;if(w.type[e]>=4&&w.type[preferred]<4&&w.type[c.e]<4)return false;if(f==null)return true;if(f.local()&&f.inside(w,w.b[c.e]))return f.inside(w,w.b[e])&&f.goals()[w.b[e]]>=0;if(!Double.isFinite(f.remainingFrom(e)))return false;double old=f.remainingFrom(c.e),best=routeCost(c,preferred),alt=routeCost(c,e);return Double.isFinite(old)&&Double.isFinite(best)&&f.remainingFrom(e)<old-.001&&alt<=best+Math.min(35,Math.max(8,best*.20));}
 double score(Simulation.Car c,int e,int preferred){double cost=congestion(c,e)+roamingPenalty(c,e);if(c.field!=null&&(!c.field.local()||!c.field.inside(w,w.b[c.e])))cost+=Math.max(0,routeCost(c,e)-routeCost(c,preferred));else cost+=Math.abs(Simulation.angleDiff(w.angle[e],w.angle[c.e]))*2+(e==preferred?0:1);return cost;}
 int alternative(Simulation.Car c,int preferred){if(!applies(c)||preferred<0||!w.junction(w.b[c.e])||c.field!=null&&!c.field.local()&&c.field.goals()[w.b[c.e]]==w.b[c.e])return preferred;
  // Correct a previously planned service shortcut even if that access road is empty.
  if(serviceShortcut(c,preferred)){int best=preferred;double bestScore=Double.POSITIVE_INFINITY;for(int e=w.head[w.b[c.e]];e>=0;e=w.next[e])if(regularAlternative(c,e)){double q=score(c,e,preferred);if(q<bestScore){best=e;bestScore=q;}}sim.deadlocks.report.adaptive(c,preferred,best,"Avoid optional service shortcut",Double.NaN,bestScore);return best;}
  double congestion=congestion(c,preferred);if(congestion<MIN_GAIN){sim.deadlocks.report.adaptive(c,preferred,preferred,"Congestion below reroute threshold",Double.NaN,Double.NaN);return preferred;}int best=preferred;double initial=score(c,preferred,preferred),bestScore=initial;for(int e=w.head[w.b[c.e]];e>=0;e=w.next[e]){if(e==preferred||!legalAlternative(c,e,preferred))continue;double q=score(c,e,preferred);if(q<bestScore-1e-6){best=e;bestScore=q;}}int selected=initial-bestScore>=MIN_GAIN?best:preferred;sim.deadlocks.report.adaptive(c,preferred,selected,selected==preferred?"No sufficiently beneficial legal detour":"Lower congestion score",initial,selected==preferred?initial:bestScore);return selected;}
 void prepare(){if(!enabled)return;refresh();for(var c:sim.cars){if(!applies(c)||c.passing||c.next<0||sim.time<c.adaptiveNextCheck)continue;double remaining=w.len[c.e]-c.p;if(remaining>Math.max(80,c.v*5)||remaining<1||c.v>1&&remaining<Math.max(8,c.v*1.5))continue;if(!w.junction(w.b[c.e]))continue;c.adaptiveNextCheck=sim.time+COOLDOWN+(c.id%7)*.4;int previous=c.next,chosen=alternative(c,previous);if(chosen!=previous){if(remaining<80){intents.computeIfPresent(previous,(k,v)->v<=1?null:v-1);intents.merge(chosen,1,Integer::sum);}c.next=chosen;reroutes++;}}}
 // Reserve room for the whole car plus the normal following gap, including moving queues.
 Simulation.Car exitBlocker(TrafficRules.Approach a){if(a.out()<0)return null;double checked=0;int edge=a.out();double eta=Simulation.clamp(a.eta(),0,2);for(int i=0;i<30&&checked<13;i++){final int k=edge;double remaining=13-checked;Simulation.Car[] blocker={null};sim.near(w.x[w.a[k]],w.z[w.a[k]],Math.min(w.len[k],remaining)+8,o->{if(o==a.car()||o.e!=k||Math.abs(o.y-w.y(k,o.p))>=2)return;double speed=o.wreckAt>=0||o.arrived?0:Math.max(0,Math.min(o.v,o.v+o.acc*eta));double predicted=o.p+speed*eta;if(o.p<remaining+4&&predicted<remaining+2&&(blocker[0]==null||o.p<blocker[0].p))blocker[0]=o;});if(blocker[0]!=null)return blocker[0];checked+=w.len[k];if(w.junction(w.b[k]))break;int next=continuation(a.car(),k);if(next<0||next==k)break;edge=next;}return null;}
 void countBlocked(){if(!enabled)return;blocked=0;for(var c:sim.cars)if(applies(c)&&c.status.startsWith("Exit blocked"))blocked++;}
}
