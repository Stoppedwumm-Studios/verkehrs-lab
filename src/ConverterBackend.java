import java.io.*;
import java.nio.file.*;
import java.util.*;

/** The server chooses only administrator-installed executables, never client-supplied paths. */
final class ConverterBackend {
 record Selection(String name, Path binary, int threads, int heap) {
  List<String> command(Path input,Path output){
   if(binary!=null)return List.of(binary.toString(),input.toAbsolutePath().toString(),output.toAbsolutePath().toString(),"--threads",Integer.toString(threads),"--memory-mb",Integer.toString(heap*1024));
   return List.of(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xmx"+heap+"g","-cp",System.getProperty("java.class.path"),"Convert",input.toAbsolutePath().toString(),output.toAbsolutePath().toString());
  }
 }
 static Path nativeBinary(){
  String file=System.getProperty("os.name","").toLowerCase(Locale.ROOT).contains("win")?"traffic-converter.exe":"traffic-converter";
  List<Path> candidates=new ArrayList<>();String env=EnvConfig.get("TRAFFIC_CONVERTER");if(env!=null&&!env.isBlank()){try{candidates.add(Path.of(env));}catch(InvalidPathException ignored){}}
  List<Path> roots=new ArrayList<>();roots.add(Path.of("").toAbsolutePath());try{Path code=Path.of(ConverterBackend.class.getProtectionDomain().getCodeSource().getLocation().toURI());roots.add(Files.isDirectory(code)?code.getParent():code.getParent());}catch(Exception ignored){}
  for(Path root:roots){if(root==null)continue;candidates.add(root.resolve("native").resolve(file));candidates.add(root.resolve("rust-converter/target/release").resolve(file));}
  for(Path p:candidates)try{if(Files.isRegularFile(p)&&Files.isExecutable(p))return p.toRealPath();}catch(IOException ignored){}
  return null;
 }
 static Selection select(String mode,int threads,int heap){
  if(!Set.of("auto","rust","java").contains(mode))throw new IllegalArgumentException("Unknown converter backend");
  int t=threads<=0?Math.min(16,Runtime.getRuntime().availableProcessors()):Math.max(1,Math.min(64,threads));
  Path rust=mode.equals("java")?null:nativeBinary();if(mode.equals("rust")&&rust==null)throw new IllegalArgumentException("Rust converter not installed. Run build-rust.sh or build-rust.ps1 on the server first.");
  return new Selection(rust==null?"Java":"Rust",rust,t,Math.max(1,Math.min(32,heap)));
 }
 static String info(){return "{\"rust\":"+(nativeBinary()!=null)+",\"defaultThreads\":"+Math.min(16,Runtime.getRuntime().availableProcessors())+"}";}
 static void cli(String[] args)throws Exception{
  if(args.length<2)throw new IllegalArgumentException("Usage: convert input.osm.pbf output-directory [--backend auto|rust|java] [--threads N] [--memory-gb N]");
  String mode="auto";int threads=0,heap=(int)Math.max(1,Math.min(32,Runtime.getRuntime().maxMemory()/(1024L*1024*1024)));
  for(int i=2;i<args.length;i+=2){if(i+1>=args.length)throw new IllegalArgumentException("Missing option value");switch(args[i]){case "--backend"->mode=args[i+1];case "--threads"->threads=Integer.parseInt(args[i+1]);case "--memory-gb"->heap=Integer.parseInt(args[i+1]);default->throw new IllegalArgumentException("Unknown option "+args[i]);}}
  Selection s=select(mode,threads,heap);System.out.println("Converter: "+s.name());Process p;try{p=new ProcessBuilder(s.command(Path.of(args[0]),Path.of(args[1]))).inheritIO().start();}catch(IOException ex){if(!mode.equals("auto")||s.binary()==null)throw ex;System.err.println("Cannot launch Rust converter; using Java: "+ex);p=new ProcessBuilder(select("java",threads,heap).command(Path.of(args[0]),Path.of(args[1]))).inheritIO().start();}final Process child=p;Thread hook=new Thread(()->{if(child.isAlive())child.destroy();});Runtime.getRuntime().addShutdownHook(hook);int exit;try{exit=child.waitFor();}finally{Runtime.getRuntime().removeShutdownHook(hook);}if(exit!=0)System.exit(exit);
 }
}
