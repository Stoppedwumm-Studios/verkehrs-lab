import java.util.*;
import java.nio.file.*;
/** Run with TRAFFIC_COMPUTE pointing at the built engine (or protocol test peer). */
public class NativeComputeTest {
 static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);System.out.println("PASS: "+message);}
 static void distances(double[] a,double[] b){check(a.length==b.length,"distance array length");for(int i=0;i<a.length;i++)if(Double.compare(a[i],b[i])!=0&&(!Double.isFinite(a[i])||!Double.isFinite(b[i])||Math.abs(a[i]-b[i])>1e-8))throw new AssertionError("Distance mismatch at "+i+": "+a[i]+" != "+b[i]);}
 static void compare(World w,World.Place target,double radius,boolean race){int[] seeds=Routing.seeds(w,target,radius);Routing.Field j=Routing.computeJava(w,target,radius,race,seeds),r=w.compute.route(target,radius,race,seeds);check(r!=null,"native route returned");check(Arrays.equals(j.next(),r.next())&&Arrays.equals(j.goals(),r.goals()),"node route parity");distances(j.distance(),r.distance());check(Arrays.equals(j.edgeNext(),r.edgeNext()),"turn-aware route parity");if(j.edgeDistance()!=null)distances(j.edgeDistance(),r.edgeDistance());}
 public static void main(String[] args)throws Exception{
  NativeCompute.mode="rust";NativeCompute.threads=4;NativeCompute.collisionMin=1;
  tryWorld(false);tryWorld(true);
  if(args.length>0){World w=new World(Path.of(args[0]));try{w.compute.start();var p=w.towns.get(w.towns.size()/2);compare(w,p,0,false);compare(w,p,2500,true);}finally{w.close();}}
 }
 static void tryWorld(boolean restrict)throws Exception{
  World w=RulesTest.cross(0,new int[8],new int[8],restrict);try{w.compute.start();check(w.compute.available(),"socket connected");var target=new World.Place("North",0,-100);compare(w,target,0,false);compare(w,target,110,true);check(w.compute.routes==2,"native route counter");
   Simulation s=new Simulation(w);for(double[] a:new double[][]{{-0.1,0,0},{0,0,0},{0,0,8},{4.9,0,0},{99,0,0},{32,32,1},{31,31,1}}){Simulation.Car c=new Simulation.Car();c.x=a[0];c.z=a[1];c.y=a[2];s.cars.add(c);}s.rebuildGrid();int[][] rows=w.compute.candidates(s.cars);check(rows!=null,"native collision batch returned");for(int i=0;i<s.cars.size();i++){var c=s.cars.get(i);List<Integer> expect=new ArrayList<>();s.near(c.x,c.z,5,o->{if(o!=c&&Math.abs(o.y-c.y)<=2)expect.add(s.cars.indexOf(o));});check(Arrays.equals(rows[i],expect.stream().mapToInt(Integer::intValue).toArray()),"candidate order and elevation parity car "+i);}
   s.cars.clear();s.density(10);s.tick(.05,Set.of());check(w.compute.collisionBatches>=2,"simulation invokes native broadphase");
   Process child=w.compute.child;child.destroyForcibly();child.waitFor();check(!w.compute.available(),"native process failure detected");Routing.Field fallback=Routing.compute(w,target,0,false);check(Double.isFinite(fallback.distance()[0]),"Java routing fallback works");s.tick(.05,Set.of());check(s.cars.stream().allMatch(c->Double.isFinite(c.x)&&Double.isFinite(c.z)),"Java simulation continues after failure");
  }finally{w.close();}
 }
}
