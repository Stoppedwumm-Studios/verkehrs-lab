import java.io.*;
import java.nio.file.*;
import java.util.*;

public class AdaptiveTrafficTest {
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
 static Simulation cross(int tag,boolean restriction)throws Exception{return RulesTest.setup(tag,new int[8],RulesTest.basic(),restriction);}
 static Simulation diamond()throws Exception{
  Path d=Files.createTempDirectory("adaptive-diamond");float[][] nodes={{0,0},{-100,0},{100,0},{50,25},{200,0}};int[][] edges={{1,0},{0,1},{0,2},{2,0},{0,3},{3,0},{3,2},{2,3},{2,4},{4,2}};
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("nodes.bin")))){for(float[] n:nodes){out.writeFloat(n[0]);out.writeFloat(n[1]);out.writeInt(0);}}
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("edges.bin")))){for(int[] e:edges){out.writeInt(e[0]);out.writeInt(e[1]);out.writeInt(3);out.writeInt(50);out.writeInt(2);out.writeInt(0);out.writeFloat(0);out.writeInt(0);}}
  Files.writeString(d.resolve("world.properties"),"format=TRJ1\nnodes=5\nedges=10\n");Files.writeString(d.resolve("names.txt"),"Test Road\n");Files.writeString(d.resolve("towns.tsv"),"");Files.writeString(d.resolve("addresses.tsv"),"");Simulation s=new Simulation(new World(d));s.desired=0;return s;
 }
 public static void main(String[] args)throws Exception{
  {var w=RulesTest.cross(0,new int[8],RulesTest.basic(),false);
   var s=new Simulation(w);var c=RulesTest.car(s,1,0,3,35,3);var stopped=RulesTest.car(s,2,3,2,95,0);stopped.arrived=true;s.rebuildGrid();s.adaptive.prepare();check(c.next==3,"Disabled mode does not change routing");s.adaptive.configure(true);s.adaptive.prepare();check(c.next!=3&&c.next!=1&&w.legalTurn(c.e,c.next),"Normal AI selects a legal, less congested exit without U-turn");check(s.adaptive.reroutes==1,"Reroute recorded");int chosen=c.next;stopped.e=chosen;s.position(stopped);s.adaptive.prepare();check(c.next==chosen,"Cooldown prevents oscillation");s.adaptive.configure(false);check(!s.adaptive.enabled&&s.adaptive.blocked==0,"Toggle off clears pressure and counters for current waits");w.close();
  }
  {var w=RulesTest.cross(0,new int[8],RulesTest.basic(),false);var group=new Simulation(w);for(int i=0;i<10;i++)RulesTest.car(group,1+i,0,3,5+i*7,0);var q=RulesTest.car(group,20,3,2,95,0);q.arrived=true;group.rebuildGrid();group.adaptive.configure(true);group.adaptive.prepare();long north=group.cars.stream().filter(c->c.e==0&&c.next==5).count(),south=group.cars.stream().filter(c->c.e==0&&c.next==7).count();check(north>0&&south>0,"Intent feedback distributes detours across multiple alternatives");w.close();}
  var s=cross(0,true);{var w=s.w;var c=RulesTest.car(s,1,0,3,35,0);var q=RulesTest.car(s,2,3,2,95,0);q.arrived=true;s.rebuildGrid();s.adaptive.configure(true);s.adaptive.prepare();check(c.next!=5&&w.legalTurn(0,c.next),"Prohibited turns remain prohibited");w.close();}
  s=cross(0,false);{var w=s.w;var c=RulesTest.car(s,1,0,3,3,2);var q=RulesTest.car(s,2,3,2,92,2.1);s.rebuildGrid();var a=s.rules.find(c);check(s.rules.exitBlocker(a)==null,"Legacy exit check permits a slowly moving queue");s.adaptive.configure(true);check(s.rules.exitBlocker(a)==q,"Adaptive exit gate detects insufficient predicted clearance");s.rules.prepare();check(s.rules.grant.get(0)==null,"Insufficient clearance prevents junction entry");q.p=25;s.position(q);s.rebuildGrid();check(s.rules.exitBlocker(a)==null,"Exit gate releases when room becomes available");s.rules.prepare();check(s.rules.grant.get(0)==c,"Clear exit receives normal intersection grant");w.close();}
  s=cross(1,false);{var w=s.w;var c=RulesTest.car(s,1,0,3,3,0);s.time=10;s.adaptive.configure(true);s.rebuildGrid();s.rules.prepare();check(s.rules.grant.get(0)==null,"Adaptive mode still obeys red lights");c.race=c.reckless=true;check(!s.adaptive.applies(c),"Race and reckless drivers exempt from adaptive mode");w.close();}
  s=diamond();{var w=s.w;var c=RulesTest.car(s,1,0,2,35,0);var q=RulesTest.car(s,2,2,3,95,0);q.arrived=true;var f=Routing.build(w,new World.Place("Goal",200,0),0,false);c.field=f;s.rebuildGrid();s.adaptive.configure(true);s.adaptive.prepare();check(c.next==4&&c.field==f&&f.remainingFrom(c.next)<f.remainingFrom(c.e),"Destination AI chooses a bounded detour that still advances toward its goal");w.close();}
  s=cross(0,false);{var w=s.w;var c=RulesTest.car(s,1,0,3,35,0);var q=RulesTest.car(s,2,3,2,95,0);q.arrived=true;c.field=Routing.build(w,new World.Place("East",100,0),0,false);s.rebuildGrid();s.adaptive.configure(true);s.adaptive.prepare();check(c.next==3,"Routed car will not take a detour that requires returning to the same junction");w.close();}
  s=cross(0,false);{var w=s.w;var c=RulesTest.car(s,1,0,3,8.05,0);c.field=Routing.build(w,new World.Place("Junction",0,0),0,false);s.adaptive.configure(true);s.rebuildGrid();s.rules.prepare();s.drive(c,.05);check(c.arrived&&w.len[c.e]-c.p>7.5,"Destination car stops short of an intersection instead of on its centre");w.close();}
 }
}
