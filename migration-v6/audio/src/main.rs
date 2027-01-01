mod dsp;
mod fft;
mod session;
mod audio;
mod streaming;
mod metadata;
mod metadata_cache;
mod library;
mod resources;
use std::io::{Read,Write};
fn run()->Result<(),String>{
    let sub=std::env::args().nth(1).ok_or("Expected analyze-prefix or preview")?;
    if sub=="analyze-prefix"{
        let mut data=Vec::new();std::io::stdin().take(8*1024*1024+1).read_to_end(&mut data).map_err(|e|e.to_string())?;
        if data.is_empty()||data.len()>8*1024*1024{return Err("Invalid input size".into())}
        let mut file=tempfile::NamedTempFile::new().map_err(|e|e.to_string())?;
        file.write_all(&data).map_err(|e|e.to_string())?;file.flush().map_err(|e|e.to_string())?;drop(data);
        let gain=audio::prefix_gain(file.path())?;
        println!("{}",serde_json::json!({"gain":gain}));return Ok(())
    }
    if sub=="library-list"{return library::run()}
    if sub=="session"{return session::run()}
    if sub=="preview"{
        let path=std::env::args_os().nth(2).ok_or("Choose a local audio file")?;
        let mut p=audio::Player::new(egui::Context::default());
        p.request_open(std::path::Path::new(&path))?;
        let deadline=std::time::Instant::now()+std::time::Duration::from_secs(30);
        while std::time::Instant::now()<deadline{
            p.refresh();if let Some(r)=p.take_open_result(){r.map_err(|e|e.to_string())?;}
            if let Some(e)=p.stream_error.take(){return Err(e)}if p.finished(){break}
            std::thread::sleep(std::time::Duration::from_millis(100));
        }
        p.stop();return Ok(())
    }
    Err("Unknown command".into())
}
fn main(){if let Err(e)=run(){eprintln!("{e}");std::process::exit(1)}}
