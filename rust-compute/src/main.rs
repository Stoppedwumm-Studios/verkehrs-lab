//! Local compute coprocessor. Wire integers and IEEE floats use Java's big endian format.
//! No external dependencies: build with rustc --edition 2021 -O.
use std::{collections::HashMap, env, io::{self, BufReader, BufWriter, Read, Write}, net::TcpStream, sync::{Arc, Mutex, mpsc}, thread};
const MAGIC: u32=0x564c4331;
const MAX_NODES:usize=80_000_000;
const MAX_EDGES:usize=160_000_000;
const MAX_PAIRS:usize=1_000_000;
fn invalid(s:&str)->io::Error{io::Error::new(io::ErrorKind::InvalidData,s)}
fn read_u8(r:&mut impl Read)->io::Result<u8>{let mut b=[0];r.read_exact(&mut b)?;Ok(b[0])}
fn read_u32(r:&mut impl Read)->io::Result<u32>{let mut b=[0;4];r.read_exact(&mut b)?;Ok(u32::from_be_bytes(b))}
fn read_f32(r:&mut impl Read)->io::Result<f32>{Ok(f32::from_bits(read_u32(r)?))}
fn read_f64(r:&mut impl Read)->io::Result<f64>{let mut b=[0;8];r.read_exact(&mut b)?;Ok(f64::from_be_bytes(b))}
fn put_u32(w:&mut impl Write,x:u32)->io::Result<()>{w.write_all(&x.to_be_bytes())}
fn put_i32(w:&mut impl Write,x:i32)->io::Result<()>{w.write_all(&x.to_be_bytes())}
fn put_f64(w:&mut impl Write,x:f64)->io::Result<()>{w.write_all(&x.to_be_bytes())}
fn count(r:&mut impl Read,max:usize)->io::Result<usize>{let n=read_u32(r)? as usize;if n>max{Err(invalid("count exceeds limit"))}else{Ok(n)}}
fn index(r:&mut impl Read,n:usize)->io::Result<usize>{let i=read_u32(r)? as usize;if i>=n{Err(invalid("invalid index"))}else{Ok(i)}}
struct Edge{a:usize,b:usize,len:f64,speed:f64,prev:i32}
struct Graph{junction:Vec<bool>,head:Vec<i32>,edges:Vec<Edge>,only:HashMap<usize,Vec<usize>>,no:HashMap<usize,Vec<usize>>}
impl Graph{
 fn read(r:&mut impl Read)->io::Result<Self>{let n=count(r,MAX_NODES)?;let m=count(r,MAX_EDGES)?;if n==0||m==0{return Err(invalid("empty graph"))}let mut junction=Vec::with_capacity(n);for _ in 0..n{junction.push(read_u8(r)?!=0)}let mut head=vec![-1;n];let mut edges=Vec::with_capacity(m);for e in 0..m{let a=index(r,n)?;let b=index(r,n)?;let len=read_f32(r)? as f64;let speed=read_u32(r)? as f64;if !len.is_finite()||len<=0.0||speed==0.0||speed>10000.0{return Err(invalid("invalid road geometry"))}edges.push(Edge{a,b,len,speed,prev:head[b]});head[b]=e as i32;}let only=Self::restrictions(r,&edges)?;let no=Self::restrictions(r,&edges)?;Ok(Self{junction,head,edges,only,no})}
 fn restrictions(r:&mut impl Read,edges:&[Edge])->io::Result<HashMap<usize,Vec<usize>>>{let mut map=HashMap::new();for _ in 0..count(r,edges.len())?{let a=index(r,edges.len())?;let n=count(r,edges.len())?;let mut row=Vec::with_capacity(n);for _ in 0..n{let b=index(r,edges.len())?;if edges[a].b!=edges[b].a{return Err(invalid("invalid restriction"))}row.push(b);}map.insert(a,row);}Ok(map)}
 fn restricted(&self)->bool{!self.only.is_empty()||!self.no.is_empty()}
 fn legal(&self,a:usize,b:usize)->bool{self.only.get(&a).map_or(true,|v|v.contains(&b))&&self.no.get(&a).map_or(true,|v|!v.contains(&b))}
 fn travel_cost(&self,e:usize,race:bool)->f64{let e=&self.edges[e];let speed=if race{(e.speed/3.6*1.65+3.0).min(70.0)}else{e.speed/3.6};e.len/speed.max(1.0)}
 fn junction_cost(&self,j:usize)->f64{if self.junction[j]{1.5}else{0.0}}
 fn cost(&self,e:usize,j:usize,race:bool)->f64{self.travel_cost(e,race)+self.junction_cost(j)}
}
// Indexed heap mirrors Java's traversal/tie handling. Decrease key avoids stale queue entries.
struct Heap{nodes:Vec<usize>,pos:Vec<usize>,n:usize}
impl Heap{
 fn new(n:usize)->Self{Self{nodes:vec![0;n+1],pos:vec![0;n],n:0}}
 fn offer(&mut self,u:usize,d:&[f64]){let mut p=self.pos[u];if p==0{self.n+=1;p=self.n;self.nodes[p]=u;self.pos[u]=p;}while p>1&&d[self.nodes[p/2]]>d[u]{self.nodes[p]=self.nodes[p/2];self.pos[self.nodes[p]]=p;p/=2;}self.nodes[p]=u;self.pos[u]=p;}
 fn pop(&mut self,d:&[f64])->Option<usize>{if self.n==0{return None}let ans=self.nodes[1];let u=self.nodes[self.n];self.n-=1;self.pos[ans]=0;if self.n>0{let mut p=1;while p*2<=self.n{let mut c=p*2;if c<self.n&&d[self.nodes[c+1]]<d[self.nodes[c]]{c+=1;}if d[u]<=d[self.nodes[c]]{break}self.nodes[p]=self.nodes[c];self.pos[self.nodes[p]]=p;p=c;}self.nodes[p]=u;self.pos[u]=p;}Some(ans)}
}
struct NodeField{next:Vec<i32>,goals:Vec<i32>,dist:Vec<f64>}
struct EdgeField{next:Vec<i32>,dist:Vec<f64>}
fn node_routes(g:&Graph,seeds:&[usize],race:bool)->NodeField{let n=g.head.len();let mut f=NodeField{next:vec![-1;n],goals:vec![-1;n],dist:vec![f64::INFINITY;n]};let mut h=Heap::new(n);for &u in seeds{f.goals[u]=u as i32;f.dist[u]=0.0;h.offer(u,&f.dist);}while let Some(v)=h.pop(&f.dist){let mut k=g.head[v];while k>=0{let e=k as usize;let u=g.edges[e].a;let q=f.dist[v]+g.travel_cost(e,race)+g.junction_cost(v);if q<f.dist[u]{f.dist[u]=q;f.next[u]=k;f.goals[u]=f.goals[v];h.offer(u,&f.dist);}k=g.edges[e].prev;}}f}
fn edge_routes(g:&Graph,seeds:&[usize],race:bool)->Option<EdgeField>{if !g.restricted(){return None}let m=g.edges.len();let mut target=vec![false;g.head.len()];for &u in seeds{target[u]=true}let mut f=EdgeField{next:vec![-1;m],dist:vec![f64::INFINITY;m]};let mut h=Heap::new(m);for e in 0..m{if target[g.edges[e].b]{f.dist[e]=0.0;h.offer(e,&f.dist);}}while let Some(k)=h.pop(&f.dist){let u=g.edges[k].a;let cost=g.cost(k,u,race);let mut i=g.head[u];while i>=0{let e=i as usize;if g.legal(e,k){let q=f.dist[k]+cost;if q<f.dist[e]{f.dist[e]=q;f.next[e]=k as i32;h.offer(e,&f.dist);}}i=g.edges[e].prev;}}Some(f)}
fn routes(g:&Graph,seeds:&[usize],race:bool,workers:usize)->(NodeField,Option<EdgeField>){if workers>1&&g.restricted(){thread::scope(|s|{let a=s.spawn(||node_routes(g,seeds,race));let b=edge_routes(g,seeds,race);(a.join().expect("route worker panicked"),b)})}else{(node_routes(g,seeds,race),edge_routes(g,seeds,race))}}
#[derive(Clone,Copy)]struct Pos{x:f64,z:f64,y:f64}
fn cell(x:f64)->i32{(x/32.0).floor() as i32}
type Grid=HashMap<(i32,i32),Vec<usize>>;
struct Batch{p:Vec<Pos>,grid:Grid,budget:std::sync::atomic::AtomicUsize,aborted:std::sync::atomic::AtomicBool}
impl Batch {
 fn new(p:Vec<Pos>)->Self{let mut grid:Grid=HashMap::new();for (i,c) in p.iter().enumerate(){grid.entry((cell(c.x),cell(c.z))).or_default().push(i);}Self{p,grid,budget:0.into(),aborted:false.into()}}
 fn rows(&self,start:usize,end:usize)->Option<Vec<Vec<u32>>>{
  use std::sync::atomic::Ordering::Relaxed;
  let mut rows=Vec::with_capacity(end-start);
  for i in start..end {if self.aborted.load(Relaxed){return None}let c=self.p[i];let mut row=Vec::new();
   for x in cell(c.x-5.0)..=cell(c.x+5.0){for z in cell(c.z-5.0)..=cell(c.z+5.0){if let Some(group)=self.grid.get(&(x,z)){for &k in group {let o=self.p[k];if i!=k&&(c.x-o.x).abs()<5.0&&(c.z-o.z).abs()<5.0&&(c.y-o.y).abs()<=2.0 {
    if self.budget.fetch_add(1,Relaxed)>=MAX_PAIRS{self.aborted.store(true,Relaxed);return None}row.push(k as u32);
   }}}}}rows.push(row);
  }Some(rows)
 }
}
struct Job{batch:Arc<Batch>,start:usize,end:usize,reply:mpsc::Sender<(usize,Option<Vec<Vec<u32>>>)>}
/// Persistent native workers, shared immutable batch, deterministic output order.
struct Pool{tx:Option<mpsc::Sender<Job>>,workers:Vec<thread::JoinHandle<()>>}
impl Pool{
 fn new(n:usize)->io::Result<Self>{let (tx,rx)=mpsc::channel::<Job>();let rx=Arc::new(Mutex::new(rx));let mut workers=Vec::new();for i in 0..n{let rx=Arc::clone(&rx);workers.push(thread::Builder::new().name(format!("compute-{i}")).spawn(move||loop{let job=match rx.lock().expect("worker queue poisoned").recv(){Ok(j)=>j,Err(_)=>return};let rows=job.batch.rows(job.start,job.end);let _=job.reply.send((job.start,rows));})?);}Ok(Self{tx:Some(tx),workers})}
 fn candidates(&self,p:Vec<Pos>)->io::Result<Option<Vec<Vec<u32>>>>{let n=p.len();if n==0{return Ok(Some(Vec::new()))}let batch=Arc::new(Batch::new(p));let chunk=(n+self.workers.len()-1)/self.workers.len();let (tx,rx)=mpsc::channel();let mut jobs=0;for start in (0..n).step_by(chunk){self.tx.as_ref().unwrap().send(Job{batch:Arc::clone(&batch),start,end:(start+chunk).min(n),reply:tx.clone()}).map_err(|_|invalid("worker queue closed"))?;jobs+=1;}drop(tx);let mut output:Vec<Vec<u32>>=(0..n).map(|_|Vec::new()).collect();let mut failed=false;for _ in 0..jobs{let (start,rows)=rx.recv().map_err(|_|invalid("worker disconnected"))?;if let Some(rows)=rows{for (j,row) in rows.into_iter().enumerate(){output[start+j]=row;}}else{failed=true;}}Ok(if failed{None}else{Some(output)})}
}
impl Drop for Pool{fn drop(&mut self){drop(self.tx.take());for w in self.workers.drain(..){let _=w.join();}}}
fn serve(stream:TcpStream,token:&[u8],workers:usize)->io::Result<()>{stream.set_nodelay(true)?;let mut r=BufReader::with_capacity(65536,stream.try_clone()?);let mut w=BufWriter::with_capacity(65536,stream);put_u32(&mut w,MAGIC)?;w.write_all(token)?;w.flush()?;if read_u32(&mut r)?!=MAGIC{return Err(invalid("handshake failed"))}let mut graph=None;let pool=Pool::new(workers)?;
 loop{let op=match read_u8(&mut r){Ok(v)=>v,Err(e) if e.kind()==io::ErrorKind::UnexpectedEof=>return Ok(()),Err(e)=>return Err(e)};match op{
 1=>{graph=Some(Graph::read(&mut r)?);w.write_all(&[1])?;},
 2=>{let g=graph.as_ref().ok_or_else(||invalid("graph not loaded"))?;let race=read_u8(&mut r)?!=0;let mut seeds=Vec::new();for _ in 0..count(&mut r,g.head.len())?{seeds.push(index(&mut r,g.head.len())?)}let (n,e)=routes(g,&seeds,race,workers);w.write_all(&[1])?;put_u32(&mut w,n.next.len() as u32)?;for i in 0..n.next.len(){put_i32(&mut w,n.next[i])?;put_i32(&mut w,n.goals[i])?;put_f64(&mut w,n.dist[i])?;}if let Some(e)=e{put_u32(&mut w,e.next.len() as u32)?;for i in 0..e.next.len(){put_i32(&mut w,e.next[i])?;put_f64(&mut w,e.dist[i])?;}}else{put_u32(&mut w,0)?;}},
 3=>{let n=count(&mut r,10_000)?;let mut p=Vec::with_capacity(n);for _ in 0..n{let c=Pos{x:read_f64(&mut r)?,z:read_f64(&mut r)?,y:read_f64(&mut r)?};if !c.x.is_finite()||!c.z.is_finite()||!c.y.is_finite(){return Err(invalid("non-finite position"))}p.push(c);}if let Some(rows)=pool.candidates(p)?{w.write_all(&[1])?;put_u32(&mut w,n as u32)?;for row in rows{put_u32(&mut w,row.len() as u32)?;for j in row{put_u32(&mut w,j)?}}}else{w.write_all(&[0])?;}},
 _=>return Err(invalid("unknown command"))};w.flush()?;}
}
fn main()->io::Result<()>{let mut args=env::args().skip(1);let mut port=None;let mut workers=thread::available_parallelism().map_or(1,|n|n.get().min(16));while let Some(arg)=args.next(){match arg.as_str(){"--version"=>{println!("traffic-compute 1 (VLC1)");return Ok(())},"--connect"=>port=Some(args.next().ok_or_else(||invalid("missing port"))?.parse::<u16>().map_err(|_|invalid("invalid port"))?),"--threads"=>workers=args.next().ok_or_else(||invalid("missing threads"))?.parse::<usize>().map_err(|_|invalid("invalid thread count"))?,_=>return Err(invalid("unknown option"))}}if !(1..=64).contains(&workers){return Err(invalid("thread count must be 1..64"))}let raw=env::var("TRAFFIC_COMPUTE_TOKEN").map_err(|_|invalid("missing session token"))?;if raw.len()!=64||!raw.is_ascii(){return Err(invalid("bad session token"))}let token=(0..32).map(|i|u8::from_str_radix(&raw[i*2..i*2+2],16).map_err(|_|invalid("bad token"))).collect::<io::Result<Vec<_>>>()?;let stream=TcpStream::connect(("127.0.0.1",port.ok_or_else(||invalid("missing --connect"))?))?;serve(stream,&token,workers)}
#[cfg(test)]mod tests{use super::*;
 #[test]fn heap_ties_and_decrease(){let mut d=vec![3.,3.,5.];let mut h=Heap::new(3);h.offer(0,&d);h.offer(1,&d);h.offer(2,&d);d[2]=1.;h.offer(2,&d);assert_eq!(h.pop(&d),Some(2));assert_eq!(h.pop(&d),Some(0));assert_eq!(h.pop(&d),Some(1));assert_eq!(h.pop(&d),None);}
 #[test]fn prohibited_turn(){let g=Graph{junction:vec![false;4],head:vec![-1,0,2,3],edges:vec![Edge{a:0,b:1,len:10.,speed:36.,prev:-1},Edge{a:1,b:2,len:10.,speed:36.,prev:-1},Edge{a:3,b:2,len:10.,speed:36.,prev:1},Edge{a:1,b:3,len:10.,speed:36.,prev:-1}],only:HashMap::new(),no:HashMap::from([(0,vec![1])])};let (n,e)=routes(&g,&[2],false,2);assert_eq!(n.next[1],1);let e=e.unwrap();assert_eq!(e.next[0],3);assert_eq!(e.dist[0],2.);}
 #[test]fn parallel_candidates_match_and_respect_height(){let p=[Pos{x:-0.1,z:0.,y:0.},Pos{x:0.,z:0.,y:0.},Pos{x:0.,z:0.,y:8.},Pos{x:4.9,z:0.,y:0.},Pos{x:99.,z:0.,y:0.}];let a=Pool::new(1).unwrap().candidates(p.to_vec()).unwrap().unwrap();assert_eq!(a,Pool::new(4).unwrap().candidates(p.to_vec()).unwrap().unwrap());assert_eq!(a[0],vec![1]);assert_eq!(a[1],vec![0,3]);assert!(a[2].is_empty());}
}
