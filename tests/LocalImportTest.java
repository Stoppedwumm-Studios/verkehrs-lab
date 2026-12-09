import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
public class LocalImportTest {
 public static void main(String[] args)throws Exception {
  Path source=Path.of(args[0]).toRealPath(); byte[] hash=MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source));
  Server.library=Files.createTempDirectory("local-import-test-");
  try {
   if(!java.awt.GraphicsEnvironment.isHeadless()){
    var t=Server.beginImport(Map.of("name","Cancel"),"Choose file");
    var f=Server.workers.submit(()->Server.runImport(t,null,false,true));
    long deadline=System.nanoTime()+10_000_000_000L;
    while((t.dialog==null||!t.dialog.isShowing())&&System.nanoTime()<deadline)Thread.sleep(50);
    if(t.dialog==null||!t.dialog.isShowing())throw new AssertionError("Dialog not shown: "+Server.job);
    t.cancel();f.get(10,java.util.concurrent.TimeUnit.SECONDS);
    if(!Server.jobState.equals("cancelled"))throw new AssertionError(Server.job);
    System.out.println("Native file dialog shown; cancellation: PASS");
   }
   var task=Server.beginImport(Map.of("name","Direct","heap","2"),"Direct source");
   Server.runImport(task,Server.validateLocalFile(source),false,false);
   if(!Server.jobState.equals("done"))throw new AssertionError(Server.job);
   if(!Files.isRegularFile(task.dest.resolve("world.properties"))||Server.world==null)throw new AssertionError("World not loaded");
   if(!Arrays.equals(hash,MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(source))))throw new AssertionError("Source modified");
   try(var list=Files.list(Server.library)){if(list.count()!=1)throw new AssertionError("Temporary upload or staging remained");}
   System.out.println("Direct conversion, world load, unchanged source, no temporary upload: PASS");
  }finally{if(Server.world!=null)Server.world.close();Server.removeStaging(Server.library);Server.workers.shutdownNow();Server.clock.shutdownNow();}
  System.exit(0);
 }
}
