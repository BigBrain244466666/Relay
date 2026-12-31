use super::{Contour,Mailbox,decode,BYTES,contour};
use std::{net::{TcpListener,TcpStream},sync::{Arc,Mutex,atomic::{AtomicBool,Ordering}},time::{Duration,Instant},io::{self,Write}};
use tungstenite::{accept_hdr_with_config,Message,protocol::WebSocketConfig,handshake::server::{Request,Response,ErrorResponse}};
fn auth(req:&Request,token:&str)->bool{
 req.uri().path()==format!("/{token}") && req.headers().get("origin").and_then(|x|x.to_str().ok())==Some("http://localhost:8765")
}
pub fn serve(listener:TcpListener,token:String,slot:Mailbox,closed:Arc<AtomicBool>,ack:Arc<Mutex<(u32,u32)>>,repaint:impl Fn()){
 // Only one authenticated connection; no public/external listener.
 let run=||->Result<(),Box<dyn std::error::Error>>{
  let (stream,_)=listener.accept()?;drop(listener);
  stream.set_read_timeout(Some(Duration::from_secs(3)))?;stream.set_write_timeout(Some(Duration::from_secs(2)))?;stream.set_nodelay(true)?;
  let mut config=WebSocketConfig::default();config.max_message_size=Some(2088);config.max_frame_size=Some(2088);config.max_write_buffer_size=8192;config.write_buffer_size=0;
  let mut ws=tungstenite::accept_hdr_with_config(stream,|req:&Request,response:Response|->Result<Response,ErrorResponse>{
    if auth(req,&token){Ok(response)}else{Err(tungstenite::http::Response::builder().status(403).body(Some("Forbidden".into())).unwrap())}
  },Some(config))?;
  let mut last=0;
  loop{
   if closed.load(Ordering::Acquire){break}
   let msg=ws.read()?;
   let binary=match msg{Message::Binary(b)=>b,Message::Close(_)=>break,_=>continue};
   let compute=Instant::now();let frame=if binary.len()==BYTES{decode(binary.as_slice().try_into()?)}else{contour::decode_spectrum(&binary)};
   let compute_us=compute.elapsed().as_micros().min(u32::MAX as u128) as u32;let f=frame.ok_or("Invalid frame")?;if f.seq<=last{return Err("Sequence regression".into())}last=f.seq;
   *slot.lock().unwrap_or_else(|e|e.into_inner())=Some(f);repaint();
   let since=Instant::now();
   // One in flight until actual draw submission: browser never queues stale frames.
   while ack.lock().unwrap_or_else(|e|e.into_inner()).0<last{
    if since.elapsed()>Duration::from_millis(1400)||closed.load(Ordering::Acquire){return Err("Draw timeout".into())}
    std::thread::sleep(Duration::from_millis(2));
   }
   let draw_us=ack.lock().unwrap_or_else(|e|e.into_inner()).1;let mut response=Vec::with_capacity(12);response.extend_from_slice(&last.to_le_bytes());response.extend_from_slice(&compute_us.to_le_bytes());response.extend_from_slice(&draw_us.to_le_bytes());ws.send(Message::Binary(response))?;
  }
  Ok(())
 };
 let _=run();closed.store(true,Ordering::Release);repaint();
}
#[cfg(test)]mod tests{
 use super::*;
 #[test]fn exact_origin_and_token(){
  let req=tungstenite::http::Request::builder().uri("/secret").header("origin","http://localhost:8765").body(()).unwrap();assert!(auth(&req,"secret"));assert!(!auth(&req,"other"));
  let req=tungstenite::http::Request::builder().uri("/secret").header("origin","https://example.com").body(()).unwrap();assert!(!auth(&req,"secret"));
 }
}
