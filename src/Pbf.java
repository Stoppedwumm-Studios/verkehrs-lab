import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Minimal OSM PBF reader, streaming one compressed blob at a time. */
final class Pbf {
 static final class R {
  byte[] a; int p,end,field,wire;
  R(byte[] a){this(a,0,a.length);} R(byte[] a,int p,int end){this.a=a;this.p=p;this.end=end;}
  long v(){long n=0;for(int s=0;s<64;s+=7){if(p>=end)throw new IllegalArgumentException("Truncated protobuf");int b=a[p++]&255;n|=(long)(b&127)<<s;if(b<128)return n;}throw new IllegalArgumentException("Bad varint");}
  boolean next(){if(p==end)return false;long n=v();field=(int)(n>>>3);wire=(int)n&7;return true;}
  R sub(){int len=Math.toIntExact(v());if(len<0||len>end-p)throw new IllegalArgumentException("Bad field length");R r=new R(a,p,p+len);p+=len;return r;}
  byte[] bytes(){R r=sub();return Arrays.copyOfRange(a,r.p,r.end);} String str(){return new String(bytes(),StandardCharsets.UTF_8);}
  void skip(){switch(wire){case 0->v();case 1->p+=8;case 2->sub();case 5->p+=4;default->throw new IllegalArgumentException("Unsupported protobuf wire "+wire);}if(p>end)throw new IllegalArgumentException("Truncated field");}
 }
 static long zig(long n){return (n>>>1)^-(n&1);}
 interface Sink {default void node(long id,double lat,double lon,Map<String,String> t)throws IOException{} default void way(long id,long[] refs,Map<String,String> t)throws IOException{} default void relation(long id,long[] refs,int[] types,String[] roles,Map<String,String> t)throws IOException{}}
 static void read(Path file,boolean nodes,boolean ways,Sink sink)throws IOException{
  try(DataInputStream in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file),1<<20))){while(true){int size;try{size=in.readInt();}catch(EOFException e){break;}if(size<1||size>65536)throw new IOException("Invalid PBF header size");R h=new R(in.readNBytes(size));String type="";int dataSize=0;while(h.next()){if(h.field==1)type=h.str();else if(h.field==3)dataSize=(int)h.v();else h.skip();}if(dataSize<0||dataSize>64*1024*1024)throw new IOException("Invalid PBF blob size");byte[] blob=in.readNBytes(dataSize);if(blob.length!=dataSize)throw new EOFException();if(!type.equals("OSMData"))continue;R b=new R(blob);byte[] raw=null,zlib=null;int rawSize=0;while(b.next()){switch(b.field){case 1->raw=b.bytes();case 2->rawSize=(int)b.v();case 3->zlib=b.bytes();default->b.skip();}}if(raw==null){if(zlib==null)throw new IOException("Only raw/zlib OSM PBF blobs supported");if(rawSize<0||rawSize>64*1024*1024)throw new IOException("Invalid raw size");try(var z=new InflaterInputStream(new ByteArrayInputStream(zlib))){raw=z.readNBytes(rawSize+1);}if(raw.length!=rawSize)throw new IOException("Incorrect decompressed length");}block(raw,nodes,ways,sink);}}
 }
 static void block(byte[] raw,boolean nodes,boolean ways,Sink sink)throws IOException{
  R r=new R(raw);ArrayList<R> groups=new ArrayList<>();ArrayList<String> st=new ArrayList<>();long latOff=0,lonOff=0;int gran=100;
  while(r.next()){switch(r.field){case 1->{R s=r.sub();while(s.next()){if(s.field==1)st.add(s.str());else s.skip();}}case 2->groups.add(r.sub());case 17->gran=(int)r.v();case 19->latOff=r.v();case 20->lonOff=r.v();default->r.skip();}}
  for(R g:groups)while(g.next()){if(g.field==1&&nodes)node(g.sub(),st,gran,latOff,lonOff,sink);else if(g.field==2&&nodes)dense(g.sub(),st,gran,latOff,lonOff,sink);else if(g.field==3&&ways)way(g.sub(),st,sink);else if(g.field==4&&nodes)relation(g.sub(),st,sink);else g.skip();}
 }
 static Map<String,String> tags(R k,R v,List<String> st){if(k==null||v==null)return Map.of();Map<String,String> t=new HashMap<>();while(k.p<k.end&&v.p<v.end)t.put(st.get((int)k.v()),st.get((int)v.v()));return t;}
 static void node(R r,List<String> st,int g,long la,long lo,Sink s)throws IOException{long id=0,lat=0,lon=0;R k=null,v=null;while(r.next())switch(r.field){case 1->id=zig(r.v());case 2->k=r.sub();case 3->v=r.sub();case 8->lat=zig(r.v());case 9->lon=zig(r.v());default->r.skip();}s.node(id,(la+g*lat)*1e-9,(lo+g*lon)*1e-9,tags(k,v,st));}
 static void dense(R r,List<String> st,int g,long la,long lo,Sink s)throws IOException{R ids=null,lats=null,lons=null,kv=null;while(r.next())switch(r.field){case 1->ids=r.sub();case 8->lats=r.sub();case 9->lons=r.sub();case 10->kv=r.sub();default->r.skip();}if(ids==null||lats==null||lons==null)return;long id=0,lat=0,lon=0;while(ids.p<ids.end){id+=zig(ids.v());lat+=zig(lats.v());lon+=zig(lons.v());Map<String,String> t=Map.of();if(kv!=null&&kv.p<kv.end){int key=(int)kv.v();if(key!=0){t=new HashMap<>();do{t.put(st.get(key),st.get((int)kv.v()));key=(int)kv.v();}while(key!=0);}}s.node(id,(la+g*lat)*1e-9,(lo+g*lon)*1e-9,t);}}
 static void way(R r,List<String> st,Sink s)throws IOException{long id=0;R k=null,v=null,refs=null;while(r.next())switch(r.field){case 1->id=r.v();case 2->k=r.sub();case 3->v=r.sub();case 8->refs=r.sub();default->r.skip();}if(refs==null)return;long[] a=new long[Math.max(4,(refs.end-refs.p)/2)];long n=0;int i=0;while(refs.p<refs.end){n+=zig(refs.v());if(i==a.length)a=Arrays.copyOf(a,i*2);a[i++]=n;}s.way(id,Arrays.copyOf(a,i),tags(k,v,st));}
 static void relation(R r,List<String> st,Sink s)throws IOException{long id=0;R k=null,v=null,roles=null,refs=null,types=null;while(r.next())switch(r.field){case 1->id=r.v();case 2->k=r.sub();case 3->v=r.sub();case 8->roles=r.sub();case 9->refs=r.sub();case 10->types=r.sub();default->r.skip();}if(roles==null||refs==null||types==null)return;Map<String,String> t=tags(k,v,st);if(!"restriction".equals(t.get("type")))return;ArrayList<Long> a=new ArrayList<>();ArrayList<Integer> b=new ArrayList<>();ArrayList<String> c=new ArrayList<>();long n=0;while(refs.p<refs.end&&roles.p<roles.end&&types.p<types.end){n+=zig(refs.v());a.add(n);b.add((int)types.v());c.add(st.get((int)roles.v()));}s.relation(id,a.stream().mapToLong(Long::longValue).toArray(),b.stream().mapToInt(Integer::intValue).toArray(),c.toArray(String[]::new),t);}
}
