import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Short-segment roundabouts: spacing, circulating priority and exit spillback. */
public class RoundaboutFlowTest {
 static void check(boolean b,String message){if(!b)throw new AssertionError(message);System.out.println("PASS: "+message);}
 static Simulation setup()throws Exception{
  Path d=Files.createTempDirectory("roundabout-flow");
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("nodes.bin")))){
   for(int i=0;i<20;i++){double a=-(i<16?i:(i-16)*4)*2*Math.PI/16,r=i<16?15:100;out.writeFloat((float)(r*Math.cos(a)));out.writeFloat((float)(r*Math.sin(a)));out.writeInt(0);}
  }
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("edges.bin")))){
   for(int i=0;i<24;i++){int a,b,flags;if(i<16){a=i;b=(i+1)%16;flags=TrafficRules.EXPLICIT_CONTROL|3;}else{int k=(i-16)/2;boolean in=(i&1)!=0;a=in?16+k:k*4;b=in?k*4:16+k;flags=TrafficRules.EXPLICIT_CONTROL;}
    out.writeInt(a);out.writeInt(b);out.writeInt(3);out.writeInt(i<16?30:50);out.writeInt(i<16?1:2);out.writeInt(flags);out.writeFloat(0);out.writeInt(0);}
  }
  Files.writeString(d.resolve("world.properties"),"format=TRJ1\nnodes=20\nedges=24\n");Files.writeString(d.resolve("names.txt"),"Roundabout test\n");Files.writeString(d.resolve("towns.tsv"),"");Files.writeString(d.resolve("addresses.tsv"),"");
  var s=new Simulation(new World(d));s.desired=0;s.recovery.enabled=false;s.active.density(ActiveTravel.WALK,0);s.active.density(ActiveTravel.BIKE,0);return s;
 }
 static Simulation.Car car(Simulation s,int e,int next,double p){return RulesTest.car(s,s.nextId++,e,next,s.w.len[e]-p,0);}
 public static void main(String[] args)throws Exception{
  var s=setup();var w=s.w;
  var ring=car(s,15,0,w.len[15]-1);var enter=car(s,17,0,w.len[17]-3);var leader=car(s,1,2,2);s.rebuildGrid();
  var a=s.rules.find(ring);var b=s.rules.find(enter);
  check(s.rules.exitBlocker(a)==null,"Circulating car can advance into a usable short-segment gap");
  check(s.rules.exitBlocker(b)==leader,"Entering car needs a larger gap across multiple ring segments");
  var lead=s.roundabouts.leader(ring,50);check(lead!=null&&lead.car()==leader&&Math.abs(lead.distance()-(1+w.len[0]+2))<.001,"Curved following distance uses directed path length");
  s.cars.remove(leader);var spur=car(s,16,17,3);s.rebuildGrid();check(s.roundabouts.leader(ring,50)==null,"Vehicle on diverging exit is not a circulating leader");
  s.cars.remove(spur);leader=car(s,0,1,0);s.rebuildGrid();check(s.rules.exitBlocker(a)==leader,"Occupied segment start is detected");w.close();
  s=setup();w=s.w;enter=car(s,17,0,w.len[17]-3);enter.field=Routing.build(w,new World.Place("Goal",w.x[17],w.z[17]),0,false);enter.next=enter.field.nextFor(enter.e);check(enter.next==0,"Assigned route enters roundabout and uses its next exit");
  var queue=car(s,18,19,4);queue.arrived=true;s.rebuildGrid();b=s.rules.find(enter);
  check(s.rules.exitBlocker(b)==null,"Normal mode uses local entry clearance");s.adaptive.configure(true);check(s.rules.exitBlocker(b)==queue,"Adaptive entry gate detects blocked planned exit beyond entry gap");
  s.rules.prepare();check(s.rules.grant.get(0)==null,"Spillback held outside roundabout");
  queue.p=30;s.position(queue);s.rebuildGrid();s.rules.prepare();check(s.rules.grant.get(0)==enter,"Entry granted when planned exit clears");w.close();
 }
}
