import java.nio.file.*;
import java.util.*;
import java.net.*;
import java.net.http.*;
import com.sun.net.httpserver.HttpServer;

/** Validate capture before removal and the real HTTP download, including retention. */
public class DeadlockReportTest {
 static void check(boolean b,String label){if(!b)throw new AssertionError(label);System.out.println("PASS: "+label);}
 public static void main(String[] args)throws Exception{
  var s=JamRecoveryTest.setup(0);s.recovery.enabled=false;s.rail.density(0);
  s.adaptive.configure(true);s.deadlocks.configure(true);
  var head=JamRecoveryTest.car(s,1,3,2,497);head.arrived=true;head.status="Arrived";
  var a=JamRecoveryTest.car(s,2,0,3,2.5);var b=JamRecoveryTest.car(s,3,0,3,9);
  var other=JamRecoveryTest.car(s,4,4,7,250);other.v=5;
  s.rebuildGrid();s.rules.prepare();s.drive(a,.05);s.drive(b,.05);
  check(a.blocker==head&&b.blocker==a,"Actual driving establishes blocked exit and following dependency");
  check(a.diagnostic!=null&&a.diagnostic.mustStop&&a.diagnostic.stopReason.startsWith("Exit blocked"),"Actual junction stop decision recorded");
  check(b.diagnostic.lead==a.id&&Double.isFinite(b.diagnostic.following),"Actual following limit recorded");
  for(int t=0;t<=60;t++){s.time=t;s.rebuildGrid();s.rules.prepare();s.drive(a,.05);s.drive(b,.05);s.deadlocks.tick();}
  check(s.cars.size()==1&&s.cars.contains(other),"Detector removes waiting queue, not unrelated car");
  var r=s.deadlocks.report;check(r.archive.size()==1&&r.error.isEmpty(),"Report captured successfully before removal");
  String latest=r.export(true);check(latest.contains("\"detectorReason\":\"Arrived vehicle blocking queue\"")&&latest.contains("\"removedCount\":3"),"Detector's actual classification and removed count retained");
  check(latest.contains("\"waitingCarId\":2,\"blockingCarId\":1")&&latest.contains("\"waitingCarId\":3,\"blockingCarId\":2"),"Dependency links retained after cars disappear");
  check(latest.contains("\"directedEdges\"")&&latest.contains("\"lastDecision\"")&&latest.contains("\"samples\""),"Graph, decisions and timeline included");
  s.deadlocks.clear();s.adaptive.configure(false);check(r.archive.size()==1&&r.history.isEmpty(),"Clearing zones and disabling retains archive, frees history");
  var fresh=new Simulation(s.w);fresh.deadlocks.report.inherit(r);check(fresh.deadlocks.report.export(true).equals(latest)&&fresh.deadlocks.report.history.isEmpty(),"Reset preserves reports without carrying stale history");
  // Use the production HTTP handler against a deterministic recorded fixture.
  Server.world=s.w;Server.sim=fresh;HttpServer http=HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),0),0);http.createContext("/",Server::handle);http.start();
  try{var client=HttpClient.newHttpClient();String url="http://127.0.0.1:"+http.getAddress().getPort()+"/api/deadlocks/export";
   var res=client.send(HttpRequest.newBuilder(URI.create(url+"?latest=1")).build(),HttpResponse.BodyHandlers.ofString());check(res.statusCode()==200&&res.body().equals(latest)&&res.headers().firstValue("Content-Disposition").orElse("").contains("deadlock-latest.json"),"Latest report download and attachment header");
   var all=client.send(HttpRequest.newBuilder(URI.create(url)).build(),HttpResponse.BodyHandlers.ofString());check(all.statusCode()==200&&all.body().equals(r.export(false)),"All reports download matches archive");
   if(args.length>0){Files.writeString(Path.of(args[0]),latest);Files.writeString(Path.of(args[0]+".all.json"),all.body());}
   fresh.deadlocks.report.archive.clear();var none=client.send(HttpRequest.newBuilder(URI.create(url)).build(),HttpResponse.BodyHandlers.ofString());check(none.statusCode()==404,"Empty archive returns a clear 404");
  }finally{http.stop(0);Server.sim=null;Server.world=null;s.w.close();}
 }
}
