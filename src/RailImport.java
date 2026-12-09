import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Optional railway overlay, shared wire format with the Rust converter. */
final class RailImport implements AutoCloseable {
 static final int RAIL=0,LIGHT=1,SUBWAY=2,TRAM=3,NARROW=4;
 static final int ELECTRIC=8,FORWARD=16,BACKWARD=32,SERVICE=64;
 final DataOutputStream edges; final BufferedWriter points; long count;
 RailImport(Path dir)throws IOException{edges=Convert.out(dir.resolve("rail-edges.bin"));points=Files.newBufferedWriter(dir.resolve("rail-points.tsv"));}
 static int kind(Map<String,String> t){return switch(t.getOrDefault("railway","")){case "rail"->RAIL;case "light_rail"->LIGHT;case "subway"->SUBWAY;case "tram"->TRAM;case "narrow_gauge"->NARROW;default->-1;};}
 static int flags(Map<String,String> t){int k=kind(t);String e=t.getOrDefault("electrified",""),one=t.getOrDefault("oneway","");if(Set.of("yes","contact_line","rail","4th_rail").contains(e))k|=ELECTRIC;if(Set.of("yes","1","true").contains(one))k|=FORWARD;else if("-1".equals(one))k|=BACKWARD;if(t.containsKey("service"))k|=SERVICE;return k;}
 static int speed(Map<String,String> t){int k=kind(t);return Math.max(5,Math.min(350,Convert.number(t.get("maxspeed"),t.containsKey("service")?40:switch(k){case TRAM->50;case SUBWAY,LIGHT,NARROW->80;default->120;})));}
 static int gauge(Map<String,String> t){return Math.max(500,Math.min(2200,Convert.number(t.get("gauge"),kind(t)==NARROW?1000:1435)));}
 void point(long id,float x,float z,Map<String,String> t)throws IOException{String kind=t.getOrDefault("railway","");if(!Set.of("station","halt","stop","signal","level_crossing","crossing","switch").contains(kind))return;points.write(id+"\t"+kind+"\t"+x+"\t"+z+"\t"+Convert.clean(t.getOrDefault("name",t.getOrDefault("ref","")))+"\n");}
 void way(Convert.Pt[] p,Map<String,String> t)throws IOException{int k=kind(t);if(k<0)return;int f=flags(t),v=speed(t),g=gauge(t);float y=t.containsKey("bridge")&&!"no".equals(t.get("bridge"))?6:"yes".equals(t.get("tunnel"))?-4:0;for(int i=1;i<p.length;i++){var a=p[i-1];var b=p[i];if(a==null||b==null||a.id()==b.id()||Math.hypot(a.x()-b.x(),a.z()-b.z())<.2)continue;edges.writeLong(a.id());edges.writeLong(b.id());edges.writeFloat(a.x());edges.writeFloat(a.z());edges.writeFloat(b.x());edges.writeFloat(b.z());edges.writeFloat(y);edges.writeInt(v);edges.writeInt(g);edges.writeInt(f);count++;}}
 public void close()throws IOException{try{edges.close();}finally{points.close();}System.out.println("Railway segments: "+count);}
}
