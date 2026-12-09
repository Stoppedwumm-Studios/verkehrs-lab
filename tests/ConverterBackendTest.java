import java.nio.file.*;
import java.util.*;
public class ConverterBackendTest {
 public static void main(String[] args)throws Exception {
  var j=ConverterBackend.select("java",0,4);if(!j.name().equals("Java")||j.binary()!=null||!j.command(Path.of("a b.pbf"),Path.of("x y")).contains("Convert"))throw new AssertionError(j);
  var a=ConverterBackend.select("auto",4,2);if((a.binary()!=null)!=a.name().equals("Rust"))throw new AssertionError(a);
  if(ConverterBackend.nativeBinary()==null){if(!a.name().equals("Java"))throw new AssertionError(a);try{ConverterBackend.select("rust",4,2);throw new AssertionError("Missing native backend silently accepted");}catch(IllegalArgumentException expected){}}
  else{var r=ConverterBackend.select("rust",4,2);var cmd=r.command(Path.of("a b.pbf"),Path.of("x y"));if(!cmd.contains("--threads")||!cmd.contains("2048")||!cmd.get(1).endsWith("a b.pbf"))throw new AssertionError(cmd);}
  try{ConverterBackend.select("/tmp/arbitrary-program",1,1);throw new AssertionError("Client can select executable path");}catch(IllegalArgumentException expected){}
  System.out.println("PASS: backend selection, missing backend, argument boundaries, arbitrary executable rejection");
 }
}
