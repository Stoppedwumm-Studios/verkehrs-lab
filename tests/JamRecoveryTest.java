import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Deterministic wait-for graph, respawn and protection tests. */
public class JamRecoveryTest {
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
 static Simulation setup(int tag)throws Exception{
  Path d=Files.createTempDirectory("jam-recovery-test");
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("nodes.bin")))){float[][] pts={{0,0},{-500,0},{500,0},{0,-500},{0,500}};for(int i=0;i<5;i++){out.writeFloat(pts[i][0]);out.writeFloat(pts[i][1]);out.writeInt(i==0?tag:0);}}
  try(var out=new DataOutputStream(Files.newOutputStream(d.resolve("edges.bin")))){for(int i=0;i<8;i++){int j=i/2+1;out.writeInt(i%2==0?j:0);out.writeInt(i%2==0?0:j);out.writeInt(3);out.writeInt(50);out.writeInt(2);out.writeInt(0);out.writeFloat(0);out.writeInt(0);}}
  Files.writeString(d.resolve("world.properties"),"format=TRJ1\nnodes=5\nedges=8\n");Files.writeString(d.resolve("names.txt"),"Test Road\n");Files.writeString(d.resolve("towns.tsv"),"");Files.writeString(d.resolve("addresses.tsv"),"");Simulation s=new Simulation(new World(d));s.desired=0;s.active.density(ActiveTravel.WALK,0);s.active.density(ActiveTravel.BIKE,0);return s;
 }
 static Simulation.Car car(Simulation s,int id,int e,int next,double remaining){return RulesTest.car(s,id,e,next,remaining,0);}
 static void mark(Simulation s){s.time=100;for(var c:s.cars){c.stationarySince=0;c.stationaryX=c.x;c.stationaryZ=c.z;}s.rebuildGrid();s.recovery.nextScan=0;}
 public static void main(String[] args)throws Exception{
  Simulation s=setup(0);var head=car(s,1,3,2,497);head.arrived=true;var follower=car(s,2,0,3,2.5);var tail=car(s,3,0,3,8);mark(s);s.rules.prepare();s.drive(follower,.05);s.drive(tail,.05);check(follower.blocker==head,"Junction records the actual blocked-exit vehicle");check(tail.blocker==follower,"Following car records the vehicle directly ahead");double x=follower.x,z=follower.z;double hx=head.x,hz=head.z;s.reservations.put(0,head);s.recovery.tick();check(s.recovery.recovered==1&&head.respawns==1&&follower.respawns==0&&tail.respawns==0,"Only head of queue is respawned");check(Math.hypot(head.x-hx,head.z-hz)>=150&&follower.x==x&&follower.z==z&&s.cars.size()==3,"Respawn is local to culprit, population and followers preserved");check(!s.reservations.containsValue(head)&&!head.arrived&&head.damage==0&&head.v==0,"Clears stale locks and resets vehicle state");s.w.close();
  s=setup(1);head=car(s,1,0,3,2.5);follower=car(s,2,0,3,8);mark(s);s.time=130;s.rules.prepare();s.drive(head,.05);s.drive(follower,.05);check(head.recoveryProtected,"Red-light wait protected by actual drive logic");s.recovery.tick();check(s.recovery.recovered==0,"Red-light queue not respawned");s.w.close();
  s=setup(0);var a=car(s,1,0,3,3);var b=car(s,2,2,1,3);var c=car(s,3,4,7,3);a.blocker=b;b.blocker=c;c.blocker=a;mark(s);s.recovery.tick();check(s.recovery.recovered==1&&a.respawns==1&&b.respawns==0&&c.respawns==0,"Break a circular dependency with exactly one car");s.w.close();
  s=setup(0);head=car(s,1,0,3,3);follower=car(s,2,0,3,9);follower.blocker=head;head.recoveryProtected=true;mark(s);s.recovery.tick();check(s.recovery.recovered==0,"Externally protected wait (pedestrian, cyclist or manual car) left alone");s.w.close();
  s=setup(0);head=car(s,1,0,3,3);follower=car(s,2,0,3,9);follower.blocker=head;mark(s);head.v=2;s.recovery.tick();check(s.recovery.recovered==0,"Moving queue head not respawned");s.w.close();
  s=setup(0);head=car(s,1,0,3,3);follower=car(s,2,0,3,9);follower.blocker=head;mark(s);s.recovery.configure(true,90);s.recovery.tick();check(s.recovery.recovered==0,"New waiting timer does not immediately recover cars");s.recovery.configure(false,30);mark(s);s.recovery.tick();check(s.recovery.recovered==0,"Disable switch stops automatic recovery");s.w.close();
  s=setup(0);head=car(s,1,0,3,3);follower=car(s,2,0,3,9);follower.blocker=head;head.race=head.reckless=true;s.racing=true;mark(s);s.recovery.tick();check(head.respawns==1&&!head.race&&!head.reckless&&s.results.get(head.id).startsWith("DNF")&&s.racing,"Recovered racer cannot gain an unfair finish");s.w.close();
  s=setup(0);head=car(s,1,0,3,3);follower=car(s,2,0,3,9);follower.blocker=head;head.field=Routing.build(s.w,new World.Place("East",500,0),0,false);var saved=head.field;mark(s);s.recovery.tick();check(head.respawns==1&&head.field==saved&&Double.isFinite(saved.remainingFrom(head.e)),"Unfinished non-race destination preserved on reachable road");s.w.close();
 }
}
