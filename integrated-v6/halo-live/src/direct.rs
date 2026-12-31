use super::{Contour,Mailbox,decode,BYTES,contour,fft};
use std::{net::{TcpListener,TcpStream},sync::{Arc,Mutex,atomic::{AtomicBool,Ordering}},time::{Duration,Instant},io::{self,Write}};
use tungstenite::{accept_hdr_with_config,Message,protocol::WebSocketConfig,handshake::server::{Request,Response,ErrorResponse}};
fn auth(req:&Request,token:&str)->bool{
 req.uri().path()==format!("/{token}") && req.headers().get("origin").and_then(|x|x.to_str().ok())==Some("http://localhost:8765")
}
pub fn serve(listener:TcpListener,token:String,slot:Mailbox,closed:Arc<AtomicBool>,ack:super::DrawAck,repaint:impl Fn(),headless:bool){
 // Only one authenticated connection; no public/external listener.
 let run=||->Result<(),Box<dyn std::error::Error>>{
  let (stream,_)=listener.accept()?;drop(listener);
  stream.set_read_timeout(Some(Duration::from_secs(3)))?;stream.set_write_timeout(Some(Duration::from_secs(2)))?;stream.set_nodelay(true)?;
  let mut config=WebSocketConfig::default();config.max_message_size=Some(fft::REQUEST);config.max_frame_size=Some(fft::REQUEST);config.max_write_buffer_size=16384;config.write_buffer_size=0;
  let mut ws=tungstenite::accept_hdr_with_config(stream,|req:&Request,response:Response|->Result<Response,ErrorResponse>{
    if auth(req,&token){Ok(response)}else{Err(tungstenite::http::Response::builder().status(403).body(Some("Forbidden".into())).unwrap())}
  },Some(config))?;
  let mut last=0;let mut analyser=fft::Analyzer::new();let mut fft_id=0;
  loop{
   if closed.load(Ordering::Acquire){break}
   let msg=ws.read()?;
   let binary=match msg{Message::Binary(b)=>b,Message::Close(_)=>break,_=>continue};
   if binary.len()==fft::REQUEST {let id=u32::from_le_bytes(binary[4..8].try_into()?);if id<=fft_id{return Err("FFT sequence regression".into())}fft_id=id;let reply=analyser.packet(&binary).ok_or("Invalid FFT packet")?;ws.send(Message::Binary(reply))?;continue;}
   let compute=Instant::now();let frame=if binary.len()==BYTES{decode(binary.as_slice().try_into()?)}else{contour::decode_spectrum(&binary)};
   let compute_us=compute.elapsed().as_micros().min(u32::MAX as u128) as u32;let f=frame.ok_or("Invalid frame")?;if f.seq<=last{return Err("Sequence regression".into())}last=f.seq;
   if headless{
    let mut response=Vec::with_capacity(1548);response.extend_from_slice(&last.to_le_bytes());response.extend_from_slice(&compute_us.to_le_bytes());response.extend_from_slice(&0_u32.to_le_bytes());for x in &f.data[..384]{response.extend_from_slice(&x.to_le_bytes())}ws.send(Message::Binary(response))?;continue;
   }
   *slot.lock().unwrap_or_else(|e|e.into_inner())=Some(f);repaint();

   // One in flight until actual draw submission: browser never queues stale frames.
   let (lock,signal)=&*ack;
   let guard=lock.lock().unwrap_or_else(|e|e.into_inner());
   let (guard,_)=signal.wait_timeout_while(guard,Duration::from_millis(1400),|v|v.0<last&&!closed.load(Ordering::Acquire)).unwrap_or_else(|e|e.into_inner());
   if guard.0<last||closed.load(Ordering::Acquire){return Err("Draw timeout".into())}
   let draw_us=guard.1;drop(guard);let mut response=Vec::with_capacity(12);response.extend_from_slice(&last.to_le_bytes());response.extend_from_slice(&compute_us.to_le_bytes());response.extend_from_slice(&draw_us.to_le_bytes());ws.send(Message::Binary(response))?;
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

 #[test]fn real_headless_socket_fft_and_contour(){
  use tungstenite::client::IntoClientRequest;
  let listener=TcpListener::bind(("127.0.0.1",0)).unwrap();let port=listener.local_addr().unwrap().port();
  let worker=std::thread::spawn(move||serve(listener,"secret".to_owned(),Arc::new(Mutex::new(None)),Arc::new(AtomicBool::new(false)),Arc::new((Mutex::new((0,0)),std::sync::Condvar::new())),||{},true));
  let mut req=format!("ws://127.0.0.1:{port}/secret").into_client_request().unwrap();req.headers_mut().insert("origin","http://localhost:8765".parse().unwrap());
  let(mut ws,_)=tungstenite::connect(req).unwrap();
  let mut b=vec![0;fft::REQUEST];b[4]=1;b[8]=1;ws.send(Message::Binary(b)).unwrap();
  let Message::Binary(reply)=ws.read().unwrap() else{panic!("Expected FFT binary")};assert_eq!(reply.len(),fft::RESPONSE);assert_eq!(f32::from_le_bytes(reply[12..16].try_into().unwrap()),-160.);
  let mut b=vec![0;2088];b[0]=1;ws.send(Message::Binary(b)).unwrap();let Message::Binary(reply)=ws.read().unwrap() else{panic!("Expected contour binary")};assert_eq!(reply.len(),1548);assert_eq!(reply[0],1);ws.close(None).unwrap();drop(ws);worker.join().unwrap();
 }
}
