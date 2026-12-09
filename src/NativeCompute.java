import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/** Optional native coprocessor. Java owns the simulation; only pure calculations cross the socket. */
final class NativeCompute implements AutoCloseable {
 static String mode="auto";
 static int threads=Math.max(1,Math.min(16,Runtime.getRuntime().availableProcessors()));
 static int collisionMin=1000;
 static final ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"native-compute-deadline");t.setDaemon(true);return t;});
 static final int MAGIC=0x564c4331, MAX_PAIRS=1_000_000;
 final World world;
 final ReentrantLock lock=new ReentrantLock();
 volatile Process child; volatile Socket socket; volatile boolean closed,failed,ready;
 volatile long routes,collisionBatches,collisionFallbacks; volatile String detail="not started";
 DataInputStream in; DataOutputStream out; boolean graphSent;
 NativeCompute(World world){this.world=world;}
 static Path binary(){
  String file=System.getProperty("os.name","").toLowerCase(Locale.ROOT).contains("win")?"traffic-compute.exe":"traffic-compute";
  String override=System.getenv("TRAFFIC_COMPUTE");
  if(override!=null&&!override.isBlank()){try{Path p=Path.of(override).toAbsolutePath();return Files.isRegularFile(p)&&Files.isExecutable(p)?p:null;}catch(InvalidPathException ex){return null;}}
  List<Path> roots=new ArrayList<>();roots.add(Path.of("").toAbsolutePath());try{roots.add(Path.of(NativeCompute.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent());}catch(Exception ignored){}
  for(Path root:roots){if(root==null)continue;Path p=root.resolve("native").resolve(file);if(Files.isRegularFile(p)&&Files.isExecutable(p))return p;}
  return null;
 }
 void start() throws IOException {
  lock.lock();try{if(ready||closed||failed||mode.equals("java"))return;Path executable=binary();if(executable==null){detail="native executable not installed";if(mode.equals("rust"))throw new IOException(detail+"; run build-rust.sh or build-rust.ps1");failed=true;return;}
   byte[] token=new byte[32];new SecureRandom().nextBytes(token);
   try(ServerSocket listener=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){listener.setSoTimeout(5000);
    ProcessBuilder pb=new ProcessBuilder(executable.toString(),"--connect",Integer.toString(listener.getLocalPort()),"--threads",Integer.toString(threads));pb.environment().put("TRAFFIC_COMPUTE_TOKEN",HexFormat.of().formatHex(token));pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);pb.redirectError(ProcessBuilder.Redirect.INHERIT);child=pb.start();
    socket=listener.accept();socket.setTcpNoDelay(true);socket.setSoTimeout(5000);in=new DataInputStream(new BufferedInputStream(socket.getInputStream(),65536));out=new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(),65536));
    if(in.readInt()!=MAGIC||!java.security.MessageDigest.isEqual(token,in.readNBytes(token.length)))throw new IOException("Native handshake mismatch");out.writeInt(MAGIC);out.flush();ready=true;detail="connected";
    System.out.println("[compute] Rust connected, workers="+threads+", pid="+child.pid());
   }catch(IOException ex){disable(ex);if(mode.equals("rust"))throw ex;}
  }finally{lock.unlock();}
 }
 private void disable(Exception ex){failed=true;detail=ex.getMessage()==null?ex.getClass().getSimpleName():ex.getMessage();ready=false;disconnect();System.err.println("[compute] Java fallback: "+detail);}
 private void disconnect(){Socket s=socket;if(s!=null)try{s.close();}catch(IOException ignored){}Process p=child;if(p!=null&&p.isAlive())p.destroyForcibly();}
 @Override public void close(){closed=true;ready=false;disconnect();}
 boolean available(){return ready&&!closed&&!failed&&child!=null&&child.isAlive();}
 String info(){return "{\"backend\":"+Server.q(available()?"Rust + Java":"Java")+",\"mode\":"+Server.q(mode)+",\"threads\":"+threads+",\"collisionMin\":"+collisionMin+",\"routes\":"+routes+",\"collisionBatches\":"+collisionBatches+",\"collisionFallbacks\":"+collisionFallbacks+",\"detail\":"+Server.q(!available()&&ready?"native process exited; Java fallback":detail)+"}";}
 /** Total wall-clock deadline, including blocked socket writes. */
 private final class Deadline implements AutoCloseable {final AtomicBoolean active=new AtomicBoolean(true);final ScheduledFuture<?> timer;Deadline(long ms){Socket current=socket;timer=deadlines.schedule(()->{if(active.compareAndSet(true,false))try{current.close();}catch(IOException ignored){}},ms,TimeUnit.MILLISECONDS);}@Override public void close(){active.set(false);timer.cancel(false);}}
 private void graph()throws IOException{if(graphSent)return;out.writeByte(1);out.writeInt(world.n);out.writeInt(world.m);for(int u=0;u<world.n;u++)out.writeBoolean(world.junction(u));for(int e=0;e<world.m;e++){out.writeInt(world.a[e]);out.writeInt(world.b[e]);out.writeFloat(world.len[e]);out.writeInt(world.speed[e]);}writeRestrictions(world.onlyTurns);writeRestrictions(world.noTurns);out.flush();if(in.readUnsignedByte()!=1)throw new IOException("Rust rejected graph");graphSent=true;}
 private void writeRestrictions(Map<Integer,Set<Integer>> map)throws IOException{out.writeInt(map.size());for(var p:map.entrySet()){out.writeInt(p.getKey());out.writeInt(p.getValue().size());for(int e:p.getValue())out.writeInt(e);}}
 Routing.Field route(World.Place place,double radius,boolean race,int[] seeds){if(!available())return null;lock.lock();try{if(!available())return null;socket.setSoTimeout(120000);try(var deadline=new Deadline(120000)){graph();out.writeByte(2);out.writeBoolean(race);out.writeInt(seeds.length);for(int u:seeds)out.writeInt(u);out.flush();if(in.readUnsignedByte()!=1||in.readInt()!=world.n)throw new IOException("Bad route response");int[] next=new int[world.n],goals=new int[world.n];double[] dist=new double[world.n];for(int u=0;u<world.n;u++){next[u]=in.readInt();goals[u]=in.readInt();dist[u]=in.readDouble();if(next[u]<-1||next[u]>=world.m||goals[u]<-1||goals[u]>=world.n||Double.isNaN(dist[u])||dist[u]<0)throw new IOException("Invalid native node route");if(next[u]>=0&&world.a[next[u]]!=u)throw new IOException("Invalid native outgoing edge");}
   int count=in.readInt();boolean restricted=!world.onlyTurns.isEmpty()||!world.noTurns.isEmpty();if(count!=(restricted?world.m:0))throw new IOException("Bad turn-aware route response");int[] en=count==0?null:new int[count];double[] ed=count==0?null:new double[count];for(int e=0;e<count;e++){en[e]=in.readInt();ed[e]=in.readDouble();if(en[e]<-1||en[e]>=world.m||Double.isNaN(ed[e])||ed[e]<0||(en[e]>=0&&!world.legalTurn(e,en[e])))throw new IOException("Invalid native turn route");}routes++;return new Routing.Field(next,goals,dist,place,radius,race,en,ed,world);}
  }catch(IOException|RuntimeException ex){disable(ex);return null;}finally{lock.unlock();}}
 /** Return candidate indices in the same grid traversal order as Simulation.near. No state mutation. */
 int[][] candidates(List<Simulation.Car> cars){if(cars.size()<collisionMin||collisionMin<=0||!available())return null;if(!lock.tryLock()){collisionFallbacks++;return null;}try{if(!available())return null;socket.setSoTimeout(150);try(var deadline=new Deadline(150)){int n=cars.size();out.writeByte(3);out.writeInt(n);for(var c:cars){out.writeDouble(c.x);out.writeDouble(c.z);out.writeDouble(c.y);}out.flush();int status=in.readUnsignedByte();if(status==0){collisionFallbacks++;return null;}if(status!=1||in.readInt()!=n)throw new IOException("Bad candidate response");int[][] rows=new int[n][];int total=0;for(int i=0;i<n;i++){int count=in.readInt();if(count<0||count>n||count>MAX_PAIRS-total)throw new IOException("Invalid native candidate count");total+=count;int[] row=new int[count];for(int j=0;j<count;j++){int k=in.readInt();if(k<0||k>=n||k==i)throw new IOException("Invalid native candidate");row[j]=k;}rows[i]=row;}collisionBatches++;return rows;}
  }catch(IOException|RuntimeException ex){collisionFallbacks++;disable(ex);return null;}finally{lock.unlock();}}
}
