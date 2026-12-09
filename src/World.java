import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.IntConsumer;

/** Compact graph plus on-demand scenery tiles. Coordinates are metres, z points south. */
final class World {
 final Map<Integer,Set<Integer>> onlyTurns=new HashMap<>(),noTurns=new HashMap<>();
 final NativeCompute compute=new NativeCompute(this);
 final Path dir; final int n,m; final float[] x,z,height,len,angle,ey; final int[] tag,a,b,type,speed,lanes,flags,name,head,inHead,next,inNext,degree; final String[] names;
 final Map<Long,Ints> roads=new HashMap<>(), majorRoads=new HashMap<>(); final List<Place> towns=new ArrayList<>();
 final LinkedHashMap<Long,List<Feature>> scenery=new LinkedHashMap<>(128,.75f,true){protected boolean removeEldestEntry(Map.Entry<Long,List<Feature>> e){return size()>96;}};
 final Map<String,Routing.Field> routeCache=new LinkedHashMap<>(4,.75f,true){protected boolean removeEldestEntry(Map.Entry<String,Routing.Field> e){return size()>2;}};
 final java.util.concurrent.ExecutorService prefetcher=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"scenery-prefetch");t.setDaemon(true);return t;});
 volatile int prefetchX=Integer.MIN_VALUE,prefetchZ=Integer.MIN_VALUE; volatile boolean prefetchRunning;
 void prefetch(double x,double z){int tx=tile(x),tz=tile(z);if(prefetchRunning||(tx==prefetchX&&tz==prefetchZ)||prefetcher.isShutdown())return;prefetchX=tx;prefetchZ=tz;prefetchRunning=true;prefetcher.submit(()->{try{for(int r=0;r<=2&&!Thread.currentThread().isInterrupted();r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++)if(Math.max(Math.abs(dx),Math.abs(dz))==r)tileData(tx+dx,tz+dz);}finally{prefetchRunning=false;}});}
 void close(){compute.close();prefetcher.shutdownNow();}
 final int[] drawStamp; int stamp; float minX=Float.POSITIVE_INFINITY,maxX=-minX,minZ=minX,maxZ=-minX;
 record Place(String label,float x,float z,int rank) {Place(String label,float x,float z){this(label,x,z,2);} public String toString(){return label;}}
 record Feature(int kind,float x,float z,float w,float d,float h,float angle){boolean contains(double xx,double zz,double margin){double dx=xx-x,dz=zz-z,cs=Math.cos(angle),sn=Math.sin(angle);return Math.abs(dx*cs+dz*sn)<w/2+margin&&Math.abs(-dx*sn+dz*cs)<d/2+margin;}}
 static final class Ints {int[] v=new int[8];int n;void add(int a){if(n==v.length)v=Arrays.copyOf(v,n*2);v[n++]=a;}}
 static long key(int x,int z){return ((long)x<<32)|(z&0xffffffffL);} static int tile(double v){return (int)Math.floor(v/1000);}
 World(Path dir)throws IOException{
  this.dir=dir;Properties p=new Properties();try(var in=Files.newInputStream(dir.resolve("world.properties"))){p.load(in);}if(!"TRJ1".equals(p.getProperty("format")))throw new IOException("Unsupported world format");n=Integer.parseInt(p.getProperty("nodes"));m=Integer.parseInt(p.getProperty("edges"));if(n==0||m==0)throw new IOException("No drivable roads in map");
  x=new float[n];z=new float[n];height=new float[n];tag=new int[n];head=new int[n];inHead=new int[n];degree=new int[n];Arrays.fill(head,-1);Arrays.fill(inHead,-1);
  a=new int[m];b=new int[m];type=new int[m];speed=new int[m];lanes=new int[m];flags=new int[m];name=new int[m];next=new int[m];inNext=new int[m];len=new float[m];angle=new float[m];ey=new float[m];drawStamp=new int[m];
  try(var in=data(dir.resolve("nodes.bin"))){for(int i=0;i<n;i++){x[i]=in.readFloat();z[i]=in.readFloat();tag[i]=in.readInt();minX=Math.min(minX,x[i]);maxX=Math.max(maxX,x[i]);minZ=Math.min(minZ,z[i]);maxZ=Math.max(maxZ,z[i]);}}
  try(var in=data(dir.resolve("edges.bin"))){for(int e=0;e<m;e++){a[e]=in.readInt();b[e]=in.readInt();type[e]=in.readInt();speed[e]=in.readInt();lanes[e]=in.readInt();flags[e]=in.readInt();ey[e]=in.readFloat();name[e]=in.readInt();int u=a[e],v=b[e];len[e]=(float)Math.max(.2,Math.hypot(x[v]-x[u],z[v]-z[u]));angle[e]=(float)Math.atan2(z[v]-z[u],x[v]-x[u]);next[e]=head[u];head[u]=e;inNext[e]=inHead[v];inHead[v]=e;if(Math.abs(ey[e])>Math.abs(height[u]))height[u]=ey[e];if(Math.abs(ey[e])>Math.abs(height[v]))height[v]=ey[e];
    if(renderEdge(e)){int x0=tile(Math.min(x[u],x[v])),x1=tile(Math.max(x[u],x[v])),z0=tile(Math.min(z[u],z[v])),z1=tile(Math.max(z[u],z[v]));for(int tx=x0;tx<=x1;tx++)for(int tz=z0;tz<=z1;tz++){long key=key(tx,tz);roads.computeIfAbsent(key,k->new Ints()).add(e);if(type[e]<=2)majorRoads.computeIfAbsent(key,k->new Ints()).add(e);}}}}
  for(int u=0;u<n;u++){int d=0;for(int e=head[u];e>=0;e=next[e])d++;for(int e=inHead[u];e>=0;e=inNext[e]){boolean found=false;for(int o=head[u];o>=0;o=next[o])if(b[o]==a[e]){found=true;break;}if(!found)d++;}degree[u]=d;}
  // Fade inferred bridge elevation into adjacent roads to avoid an abrupt vertical step.
  for(int pass=0;pass<6;pass++){float[] h=height.clone();for(int e=0;e<m;e++){int u=a[e],v=b[e];float loss=len[e]*.09f;if(h[u]==0&&Math.abs(h[v])>loss)height[u]=Math.copySign(Math.max(Math.abs(height[u]),Math.abs(h[v])-loss),h[v]);if(h[v]==0&&Math.abs(h[u])>loss)height[v]=Math.copySign(Math.max(Math.abs(height[v]),Math.abs(h[u])-loss),h[u]);}}
  Path restrictions=dir.resolve("restrictions.tsv");if(Files.isRegularFile(restrictions)){try(var lines=Files.lines(restrictions)){lines.forEach(line->{String[] q=line.split("\t");if(q.length==3){int a=Integer.parseInt(q[0]),b=Integer.parseInt(q[1]);if(a>=0&&a<m&&b>=0&&b<m&&this.b[a]==this.a[b])("1".equals(q[2])?onlyTurns:noTurns).computeIfAbsent(a,k->new HashSet<>()).add(b);}});}}
  names=Files.readAllLines(dir.resolve("names.txt")).toArray(String[]::new);try(var lines=Files.lines(dir.resolve("towns.tsv"))){lines.forEach(s->{Place q=parse(s);if(q!=null)towns.add(q);});}towns.sort(Comparator.comparing(Place::label,String.CASE_INSENSITIVE_ORDER));
 }
 static DataInputStream data(Path p)throws IOException{return new DataInputStream(new BufferedInputStream(Files.newInputStream(p),1<<17));}
 static Place parse(String s){try{String[] a=s.split("\t");return new Place(a[0].strip(),Float.parseFloat(a[1]),Float.parseFloat(a[2]),a.length>3?Math.max(0,Math.min(2,Integer.parseInt(a[3]))):2);}catch(Exception e){return null;}}
 boolean legalTurn(int in,int out){if(in<0||out<0||b[in]!=a[out])return false;Set<Integer> only=onlyTurns.get(in),no=noTurns.get(in);return (only==null||only.contains(out))&&(no==null||!no.contains(out));}
 boolean renderEdge(int e){return (flags[e]&1)!=0||a[e]<b[e];}
 boolean junction(int u){return degree[u]>2||tag[u]!=0;}
 double width(int e){return (flags[e]&1)!=0?Math.max(3.6,lanes[e]*3.35+.6):Math.max(5.5,lanes[e]*3.05+.6);}
 double offset(int e){return (flags[e]&1)!=0?Math.max(0,width(e)/2-1.8):width(e)/4;}
 String roadName(int e){return name[e]>=0&&name[e]<names.length?names[name[e]]:"";}
 double y(int e,double p){return height[a[e]]+(height[b[e]]-height[a[e]])*Math.max(0,Math.min(1,p/len[e]));}
 void nearRoads(double xx,double zz,double r,IntConsumer f){rectRoads(xx-r,zz-r,xx+r,zz+r,f);}
 void rectRoads(double x0,double z0,double x1,double z1,IntConsumer f){rectRoads(x0,z0,x1,z1,false,f);}
 synchronized void rectRoads(double x0,double z0,double x1,double z1,boolean major,IntConsumer f){if(++stamp==Integer.MAX_VALUE){Arrays.fill(drawStamp,0);stamp=1;}int current=stamp;for(int tx=tile(x0);tx<=tile(x1);tx++)for(int tz=tile(z0);tz<=tile(z1);tz++){Ints l=(major?majorRoads:roads).get(key(tx,tz));if(l==null)continue;for(int i=0;i<l.n;i++){int e=l.v[i];if(drawStamp[e]==current)continue;drawStamp[e]=current;int u=a[e],v=b[e];if(Math.max(x[u],x[v])<x0||Math.min(x[u],x[v])>x1||Math.max(z[u],z[v])<z0||Math.min(z[u],z[v])>z1)continue;f.accept(e);}}}
 record Snap(int edge,double progress,double distance){}
 Snap snap(double xx,double zz){return snap(xx,zz,Double.NaN);}
 Snap snap(double xx,double zz,double yy){Snap[] best={new Snap(-1,0,Double.POSITIVE_INFINITY)};for(double r=100;r<=6400;r*=2){nearRoads(xx,zz,r,e->{double dx=x[b[e]]-x[a[e]],dz=z[b[e]]-z[a[e]],p=Math.max(0,Math.min(1,((xx-x[a[e]])*dx+(zz-z[a[e]])*dz)/(dx*dx+dz*dz)));double d=Math.hypot(xx-x[a[e]]-p*dx,zz-z[a[e]]-p*dz);if(Double.isFinite(yy))d=Math.hypot(d,(y(e,p*len[e])-yy)*2);if(d<best[0].distance)best[0]=new Snap(e,p*len[e],d);});if(best[0].distance<r)return best[0];}return best[0];}
 List<Feature> tileData(int tx,int tz){long k=key(tx,tz);List<Feature> f;synchronized(scenery){f=scenery.get(k);if(f!=null)return f;}f=new ArrayList<>();Path p=dir.resolve("tiles").resolve(tx+"_"+tz+".bin");if(Files.isRegularFile(p)){try(var in=data(p)){while(true){int kind=in.read();if(kind<0)break;float xx=in.readFloat(),zz=in.readFloat();if(kind==2)f.add(new Feature(kind,xx,zz,2,2,6,0));else if(kind==1||kind==3||kind==4){float w=in.readFloat(),d=in.readFloat(),h=kind==3?in.readUnsignedByte():in.readFloat(),angle=kind==4?in.readFloat():0;f.add(new Feature(kind==4?1:kind,xx,zz,w,d,h,angle));}else throw new IOException("Invalid scenery record");}}catch(IOException ex){System.err.println("Cannot load tile "+p+": "+ex);}}synchronized(scenery){List<Feature> existing=scenery.get(k);if(existing!=null)return existing;scenery.put(k,f);}return f;}
 void nearScenery(double xx,double zz,double r,java.util.function.Consumer<Feature> c){for(int tx=tile(xx-r-100);tx<=tile(xx+r+100);tx++)for(int tz=tile(zz-r-100);tz<=tile(zz+r+100);tz++)for(Feature f:tileData(tx,tz))if(Math.abs(f.x-xx)<=r+Math.hypot(f.w,f.d)/2&&Math.abs(f.z-zz)<=r+Math.hypot(f.w,f.d)/2)c.accept(f);}
 List<Place> search(String q)throws IOException{String[] tokens=q.toLowerCase(Locale.ROOT).strip().split("\\s+");List<Place> res=new ArrayList<>();if(q.isBlank())return res;Set<String> seen=new HashSet<>();try(var r=Files.newBufferedReader(dir.resolve("addresses.tsv"))){String s;while((s=r.readLine())!=null&&res.size()<60){Place p=parse(s);if(p!=null&&matches(p.label,tokens)&&seen.add(p.label))res.add(p);}}for(Place p:towns)if(matches(p.label,tokens)&&seen.add(p.label))res.add(p);
  // Street-only search, with optional town name disambiguation using the nearest named settlement.
  if(res.size()<60){String[] all=names;Set<Integer> matching=new HashSet<>();for(int i=0;i<all.length;i++)if(!all[i].isBlank()&&all[i].toLowerCase(Locale.ROOT).contains(tokens[0]))matching.add(i);Set<String> streets=new HashSet<>();for(int e=0;e<m&&res.size()<80;e++)if(matching.contains(name[e])){float xx=(x[a[e]]+x[b[e]])/2,zz=(z[a[e]]+z[b[e]])/2;String street=roadName(e),label=street;if(tokens.length>1){Place t=nearestTown(xx,zz);label=street+(t==null?"":" — "+t.label);}if(matches(label,tokens)&&streets.add(label)&&seen.add(label))res.add(new Place(label,xx,zz));}}
  return res;}
 static boolean matches(String s,String[] tokens){s=s.toLowerCase(Locale.ROOT);for(String t:tokens)if(!s.contains(t))return false;return true;}
 Place nearestTown(double xx,double zz){Place best=null;double bd=Double.POSITIVE_INFINITY;for(Place p:towns){double d=(p.x-xx)*(p.x-xx)+(p.z-zz)*(p.z-zz);if(d<bd){bd=d;best=p;}}return best;}
}
