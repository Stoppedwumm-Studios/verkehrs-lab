import java.nio.file.*;
import java.util.*;
/** Real-map service road regressions and synthetic turn/spacing checks. */
public class ServiceRoadFlowTest {
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
 public static void main(String[] args)throws Exception{
  var types=RulesTest.basic();types[5]=types[4]=4;
  var s=RulesTest.setup(0,new int[8],types,false);var w=s.w;
  var c=RulesTest.car(s,1,0,3,35,0);var q=RulesTest.car(s,2,3,2,96,0);q.arrived=true;s.rebuildGrid();s.adaptive.configure(true);s.adaptive.prepare();check(c.next!=5,"Congestion cannot divert a normal driver into an optional service road");
  c.next=5;c.adaptiveNextCheck=0;s.adaptive.prepare();check(c.next!=5&&c.next!=1,"Previously selected service shortcut is replanned to a normal road");
  for(int j=0;j<100;j++)checkSilent(s.choose(c)!=5,"Roaming turn preference");check(true,"100 regional turn choices avoid optional service road");
  c.field=Routing.build(w,new World.Place("Service destination",0,-100),0,false);c.next=s.choose(c);check(c.next==5,"A destination on a service road remains reachable");
  c.field=null;c.next=5;c.adaptiveNextCheck=0;s.adaptive.configure(false);s.adaptive.prepare();check(c.next==5,"Disabled mode preserves selected turn");w.close();
  types=RulesTest.basic();types[3]=types[5]=types[7]=4;s=RulesTest.setup(0,new int[8],types,false);w=s.w;c=RulesTest.car(s,1,0,3,35,0);s.adaptive.configure(true);check(s.adaptive.roamingPenalty(c,3)==0,"Service road allowed when there is no non-reversing regular alternative");w.close();
  s=RulesTest.setup(0,new int[8],RulesTest.basic(),false);w=s.w;c=RulesTest.car(s,1,0,5,4,0);q=RulesTest.car(s,2,5,4,92,0);s.adaptive.configure(true);s.rebuildGrid();var ahead=s.roundabouts.leader(c,50);check(ahead!=null&&ahead.car()==q&&Math.abs(ahead.distance()-12)<.001,"Leader on perpendicular bend is detected at along-road distance");w.close();
  if(args.length==0)return;
  w=new World(Path.of(args[0]));s=new Simulation(w);s.recovery.enabled=false;s.active.density(ActiveTravel.WALK,0);s.active.density(ActiveTravel.BIKE,0);s.rail.density(0);s.adaptive.configure(true);
  // Vechta fixture: Visbeker Damm to Lattweg via the access road in the report.
  // Find the two street names and shared service connections, not hardcoded IDs.
  int junction=-1,regular=-1,service=-1,in=-1;for(int e=0;e<w.m;e++){if(w.type[e]!=4)continue;int u=w.a[e];if(Math.hypot(w.x[u]+48135.78,w.z[u]+15453.02)>5)continue;int r=-1,i=-1;for(int k=w.head[u];k>=0;k=w.next[k])if(w.type[k]<4&&w.names[w.name[k]].equals("Visbeker Damm")){r=k;break;}if(r<0)continue;for(int k=w.inHead[u];k>=0;k=w.inNext[k])if(w.type[k]<4&&w.a[k]!=w.b[r]&&w.names[w.name[k]].equals("Visbeker Damm")&&w.legalTurn(k,r)&&w.legalTurn(k,e)){i=k;break;}if(i>=0&&w.len[i]>8){junction=u;regular=r;service=e;in=i;break;}}
  check(junction>=0,"Screenshot service-road entrance found on Visbeker Damm");c=RulesTest.car(s,1,in,service,Math.min(w.len[in]-1,12),0);s.rebuildGrid();s.adaptive.prepare();check(c.next!=service&&w.type[c.next]<4,"Adaptive roaming rejects real service-road shortcut");w.close();
 }
 static void checkSilent(boolean b,String label){if(!b)throw new AssertionError(label);}
}
