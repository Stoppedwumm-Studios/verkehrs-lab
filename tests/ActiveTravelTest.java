import java.nio.file.*;
import java.util.*;
public class ActiveTravelTest {
 static void check(boolean b,String s){if(!b)throw new AssertionError(s);System.out.println("PASS: "+s);}
 public static void main(String[] args)throws Exception{
  World w=new World(Path.of(args[0]));Simulation s=new Simulation(w);s.density(0);ActiveTravel a=s.active;check(a.mapped,"Mapped walking/cycling graph");check(a.walking.length>0&&a.cycling.length>0,"Both transport modes have spawnable paths");
  a.density(ActiveTravel.WALK,40);a.density(ActiveTravel.BIKE,20);a.hour=8;for(int i=0;i<1200;i++)s.tick(.05,Set.of());check(a.pedestrians==40&&a.bicycles==20,"Independent population controls");check(a.people.stream().allMatch(p->Double.isFinite(p.x)&&Double.isFinite(p.z)&&Double.isFinite(p.v)&&(a.flags[p.e]&p.mode)!=0),"Finite states and legal mode edges");check(a.people.stream().anyMatch(p->p.activity.equals("Work / school")),"Morning routine");
  a.hour=23;for(int i=0;i<6000;i++)s.tick(.05,Set.of());check(a.people.stream().anyMatch(p->p.activity.equals("Home")),"Evening return-home routine");
  // Controlled car/cyclist following and physical contact guard on a straight road.
  int e=s.spawnEdges[0];var c=new Simulation.Car();c.e=e;c.p=2;c.lateral=w.offset(e);c.v=10;s.position(c);var p=new ActiveTravel.Person();p.mode=ActiveTravel.BIKE;p.e=a.cycling[0];p.x=c.x+Math.cos(c.heading)*8;p.z=c.z+Math.sin(c.heading)*8;p.y=c.y;p.h=c.heading;p.v=3;a.people.clear();a.people.add(p);a.rebuild();check(a.carLimit(c,15)<15,"Car slows behind a cyclist");check(a.movementCap(c,10)<10,"Vehicle movement capped before contact");check(a.manualBlocked(c.x,c.z,p.x,p.z,c.y),"Manual swept collision guard");w.close();
 }
}
