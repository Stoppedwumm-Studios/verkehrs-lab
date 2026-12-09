import java.io.*;
import java.nio.file.*;
import java.util.*;
/** Deterministic isolated junction regressions; x east, z south. */
public class RulesTest {
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
 static World cross(int tag,int[] flags,int[] types,boolean restriction)throws Exception{Path d=Files.createTempDirectory("rules-test");try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("nodes.bin")))){float[][] pts={{0,0},{-100,0},{100,0},{0,-100},{0,100}};for(int i=0;i<5;i++){out.writeFloat(pts[i][0]);out.writeFloat(pts[i][1]);out.writeInt(i==0?tag:0);}}try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("edges.bin")))){for(int i=0;i<8;i++){int j=i/2+1;out.writeInt(i%2==0?j:0);out.writeInt(i%2==0?0:j);out.writeInt(types[i]);out.writeInt(50);out.writeInt(2);out.writeInt(flags[i]);out.writeFloat(0);out.writeInt(0);}}Files.writeString(d.resolve("world.properties"),"format=TRJ1\nnodes=5\nedges=8\n");Files.writeString(d.resolve("names.txt"),"Test Road\n");Files.writeString(d.resolve("towns.tsv"),"");Files.writeString(d.resolve("addresses.tsv"),"");if(restriction)Files.writeString(d.resolve("restrictions.tsv"),"0\t5\t0\n");return new World(d);}
 static Simulation setup(int tag,int[] flags,int[] types,boolean restriction)throws Exception{Simulation s=new Simulation(cross(tag,flags,types,restriction));s.desired=0;return s;}
 static Simulation.Car car(Simulation s,int id,int e,int next,double remaining,double speed){var c=new Simulation.Car();c.id=id;c.e=e;c.next=next;c.p=s.w.len[e]-remaining;c.v=speed;c.lateral=s.w.offset(e);s.position(c);s.cars.add(c);s.desired=s.cars.size();return c;}
 static void prepare(Simulation s){s.rebuildGrid();s.rules.prepare();}
 static int[] basic(){int[] a=new int[8];Arrays.fill(a,3);return a;}
 public static void main(String[] args)throws Exception{
  int[] f=new int[8],t=basic();Simulation s=setup(0,f,t,false);var a=car(s,1,0,3,5,3);var b=car(s,2,6,5,5,3);prepare(s);check(s.rules.grant.get(0)==b,"Rechts vor links");s.w.close();
  s=setup(0,f,t,false);a=car(s,1,0,5,5,3);b=car(s,2,2,1,5,3);prepare(s);check(s.rules.grant.get(0)==b,"Left turn yields to oncoming straight traffic");s.w.close();
  f=new int[8];f[0]=TrafficRules.EXPLICIT_CONTROL|TrafficRules.YIELD;f[6]=TrafficRules.PRIORITY;s=setup(0,f,t,false);a=car(s,1,0,3,3,1);b=car(s,2,6,5,6,4);prepare(s);check(s.rules.grant.get(0)==b,"Yield and priority road");s.w.close();
  f=new int[8];f[0]=TrafficRules.EXPLICIT_CONTROL|TrafficRules.STOP;s=setup(0,f,t,false);a=car(s,1,0,3,2.5,0);prepare(s);check(s.rules.grant.get(0)==null,"STOP cannot reserve before full stop");for(int i=0;i<25;i++)s.tick(.05,Set.of());check(a.stopNode==0,"STOP requires one second standstill");s.w.close();
  f=new int[8];f[6]=2;f[5]=2;s=setup(0,f,t,false);a=car(s,1,0,5,4,3);b=car(s,2,6,5,5,3);prepare(s);check(s.rules.grant.get(0)==b,"Circulating roundabout traffic has priority");s.w.close();
  f=new int[8];t=basic();t[0]=1;t[3]=0;t[2]=0;s=setup(0,f,t,false);a=car(s,1,0,3,4,3);b=car(s,2,2,1,5,3);prepare(s);check(s.rules.grant.get(0)==b,"Autobahn mainline priority");s.w.close();
  t=basic();s=setup(0,f,t,false);a=car(s,1,0,3,4,3);b=car(s,2,3,1,97,0);b.arrived=true;prepare(s);check(s.rules.grant.get(0)==null,"Blocked exit prevents entry");s.w.close();
  s=setup(1,f,t,false);a=car(s,1,0,3,2.5,0);s.time=10;prepare(s);check(s.rules.grant.get(0)==null,"Red light stops eastbound approach");a.reckless=a.race=true;prepare(s);check(s.rules.grant.get(0)==a,"Racer ignores red but still uses conflict gate");s.w.close();
  check(TrafficRules.phase(0,0,Math.PI/2)==2&&TrafficRules.phase(24,0,Math.PI/2)==3&&TrafficRules.phase(28,0,0)==1&&TrafficRules.phase(30,0,0)==2,"German red/red-amber/green/amber sequence");
  s=setup(0,f,t,true);check(!s.w.legalTurn(0,5)&&s.w.legalTurn(0,3),"Mapped prohibited turn");Routing.Field route=Routing.build(s.w,new World.Place("North",0,-100),0,false);check(route.nextFor(0)!=5&&Double.isFinite(route.remainingFrom(0)),"Routing detours around prohibited turn");s.w.close();
 }
}
