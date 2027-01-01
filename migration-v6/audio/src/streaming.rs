 //! Bounded, incremental FFmpeg transport. No decoded temporary files.
use rodio::Source;
use std::{
    io::{self, Read},
    path::{Path, PathBuf},
    process::{Command, Stdio},
    sync::{Arc, Mutex, atomic::{AtomicBool, AtomicU64, Ordering}, mpsc::{self, Receiver, SyncSender, TrySendError, TryRecvError}},
    thread,
    time::{Duration, Instant},
};

pub const RATE: u32 = 48_000;
pub const CHANNELS: u16 = 2;
const BLOCK_BYTES: usize = 3_840; // 20 ms of stereo s16 PCM
const QUEUE_BLOCKS: usize = 50; // one second, plus producer/consumer blocks
const START_TIMEOUT: Duration = Duration::from_secs(8);

pub type Cancel = Arc<AtomicBool>;
pub fn cancel_token() -> Cancel { Arc::new(AtomicBool::new(false)) }
pub fn cancelled(token: &Cancel) -> bool { token.load(Ordering::Acquire) }
pub fn cancel(token: &Cancel) { token.store(true, Ordering::Release); }

pub fn tool(name: &str) -> Option<PathBuf> {
    let exe = if cfg!(windows) { format!("{name}.exe") } else { name.to_owned() };
    // Explicit portable installation and absolute PATH entries only.
    let adjacent = std::env::current_exe().ok().and_then(|p| p.parent().map(|d| d.join("codecs").join(&exe)));
    if let Some(p) = adjacent.filter(|p| p.is_file()) { return Some(p); }
    std::env::var_os("PATH").and_then(|paths| std::env::split_paths(&paths)
        .filter(|p| p.is_absolute()).map(|p| p.join(&exe)).find(|p| p.is_file()))
}
fn command(name: &str) -> Result<Command, String> {
    let mut cmd = Command::new(tool(name).ok_or_else(|| format!("{name} not found. Run Setup-Codecs.ps1 or add FFmpeg/FFprobe to PATH."))?);
    #[cfg(windows)] { use std::os::windows::process::CommandExt; cmd.creation_flags(0x08000000); }
    cmd.stdin(Stdio::null());
    Ok(cmd)
}

// Probe duration without scanning or decoding the file. Unknown duration is OK.
pub fn probe(path: &Path, request: &Cancel) -> Option<Duration> {
    let mut cmd = command("ffprobe").ok()?;
    cmd.args(["-v", "error", "-protocol_whitelist", "file,pipe", "-show_entries", "format=duration",
        "-of", "default=noprint_wrappers=1:nokey=1", "-i"]).arg(path);
    let mut child = cmd.stdout(Stdio::piped()).stderr(Stdio::null()).spawn().ok()?;
    let _registration=crate::resources::Guard::new(child.id(),"ffprobe");
    let deadline = Instant::now() + Duration::from_secs(3);
    loop {
        if cancelled(request) || Instant::now() >= deadline {
            let _ = child.kill(); let _ = child.wait(); return None;
        }
        match child.try_wait() {
            Ok(Some(status)) => {
                if !status.success() { return None; }
                let mut bytes = Vec::new();
                child.stdout.take()?.take(4096).read_to_end(&mut bytes).ok()?;
                let text = String::from_utf8(bytes).ok()?;
                let seconds: f64 = text.trim().parse().ok()?;
                if seconds.is_finite() && seconds > 0.0 && seconds < 1e10 {
                    return Some(Duration::from_secs_f64(seconds));
                }
                return None;
            }
            Ok(None) => thread::sleep(Duration::from_millis(10)),
            Err(_) => { let _ = child.kill(); let _ = child.wait(); return None; }
        }
    }
}

#[derive(Default)]
pub struct Stats {
    pub cancel: AtomicBool,
    pub finished: AtomicBool,
    pub starvation_frames: AtomicU64,
    pub consumed_samples: AtomicU64,
    pub error: Mutex<Option<String>>,
}
impl Stats {
    pub fn stop(&self) { self.cancel.store(true, Ordering::Release); }
    fn stopped(&self) -> bool { self.cancel.load(Ordering::Acquire) }
    fn fail(&self, message: String) {
        if !self.stopped() {
            if let Ok(mut e) = self.error.lock() { if e.is_none() { *e = Some(message); } }
        }
    }
}

fn send_block(tx: &SyncSender<Vec<i16>>, mut block: Vec<i16>, stats: &Stats) -> bool {
    loop {
        if stats.stopped() { return false; }
        match tx.try_send(block) {
            Ok(()) => return true,
            Err(TrySendError::Full(b)) => { block = b; thread::sleep(Duration::from_millis(4)); }
            Err(TrySendError::Disconnected(_)) => return false,
        }
    }
}
fn produce(mut read: impl Read, tx: SyncSender<Vec<i16>>, stats: Arc<Stats>) {
    let mut bytes = [0u8; BLOCK_BYTES];
    while !stats.stopped() {
        let mut n = 0;
        while n < bytes.len() && !stats.stopped() {
            match read.read(&mut bytes[n..]) {
                Ok(0) => break,
                Ok(k) => n += k,
                Err(e) if e.kind() == io::ErrorKind::Interrupted => continue,
                Err(e) => { stats.fail(format!("PCM pipe read: {e}")); return; }
            }
        }
        if n == 0 { break; }
        if n % 4 != 0 { stats.fail("Decoder returned a partial stereo frame".into()); return; }
        let block = bytes[..n].chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect();
        if !send_block(&tx, block, &stats) { break; }
        if n < bytes.len() { break; }
    }
}

pub struct StreamSource {
    rx: Receiver<Vec<i16>>,
    block: Vec<i16>,
    index: usize,
    // When starving, insert a complete stereo frame to preserve channel alignment.
    silence_right: bool,
    duration: Option<Duration>,
    pub stats: Arc<Stats>,
}
impl StreamSource {
    pub fn start(path: &Path, offset: f32, duration: Option<Duration>, request: &Cancel) -> Result<Self, String> {
        Self::start_tempo(path,offset,duration,request,1.0)
    }
    pub fn start_tempo(path: &Path, offset: f32, duration: Option<Duration>, request: &Cancel, tempo:f32) -> Result<Self,String> {
        if !tempo.is_finite() || !(0.5..=2.0).contains(&tempo){return Err("Invalid tempo".into())}
        if cancelled(request) { return Err("Cancelled".into()); }
        let mut cmd = command("ffmpeg")?;
        cmd.args(["-nostdin", "-hide_banner", "-loglevel", "error", "-protocol_whitelist", "file,pipe"]);
        if offset > 0.0 { cmd.arg("-ss").arg(format!("{offset:.3}")); }
        cmd.arg("-i").arg(path).args(["-map", "0:a:0", "-vn", "-sn", "-dn", "-ac", "2", "-ar", "48000"]);
        if tempo != 1.0 {cmd.arg("-af").arg(format!("atempo={tempo:.6}"));}
        cmd.args(["-c:a", "pcm_s16le", "-f", "s16le", "pipe:1"]);
        let mut child = cmd.stdout(Stdio::piped()).stderr(Stdio::piped()).spawn().map_err(|e| e.to_string())?;
        let registration=crate::resources::Guard::new(child.id(),"ffmpeg");
        let Some(stdout) = child.stdout.take() else { let _=child.kill(); let _=child.wait(); return Err("Missing PCM pipe".into()); };
        let Some(mut stderr) = child.stderr.take() else { let _=child.kill(); let _=child.wait(); return Err("Missing stderr pipe".into()); };
        let stats = Arc::new(Stats::default());
        let (tx, rx) = mpsc::sync_channel(QUEUE_BLOCKS);
        let reader_stats = stats.clone();
        let reader_tx = tx.clone();
        let reader = thread::spawn(move || produce(stdout, reader_tx, reader_stats));
        let errors = thread::spawn(move || {
            let mut log = Vec::new(); let mut buf = [0u8; 1024];
            while let Ok(n) = stderr.read(&mut buf) {
                if n == 0 { break; }
                let keep = n.min(4096usize.saturating_sub(log.len()));
                log.extend_from_slice(&buf[..keep]); // drain excess, never accumulate it
            }
            String::from_utf8_lossy(&log).into_owned()
        });
        let monitor = stats.clone();
        thread::spawn(move || {
            let _registration=registration;
            // The monitor keeps a sender alive until the process exit status is known.
            let mut last_consumed=0;
            let mut last_starved=0;
            let mut last_progress=Instant::now();
            let status = loop {
                if monitor.stopped() {
                    let _ = child.kill(); break child.wait();
                }
                let consumed=monitor.consumed_samples.load(Ordering::Relaxed);
                let starved=monitor.starvation_frames.load(Ordering::Relaxed);
                if consumed!=last_consumed || starved==last_starved {last_progress=Instant::now();}
                if starved>last_starved && last_progress.elapsed()>Duration::from_secs(5) {
                    monitor.fail("PCM stream starved for over five seconds".into());
                    monitor.stop();let _=child.kill();break child.wait();
                }
                last_consumed=consumed;last_starved=starved;
                match child.try_wait() {
                    Ok(Some(status)) => break Ok(status),
                    Ok(None) => thread::sleep(Duration::from_millis(10)),
                    Err(e) => { let _ = child.kill(); let _ = child.wait(); break Err(e); }
                }
            };
            let log = errors.join().unwrap_or_default();
            match status {
                Ok(s) if !s.success() => monitor.fail(format!("FFmpeg {s}: {}", log.chars().take(400).collect::<String>())),
                Err(e) => monitor.fail(format!("FFmpeg wait: {e}")),
                _ => {}
            }
            let _ = reader.join();
            drop(tx);
            monitor.finished.store(true,Ordering::Release);
        });
        let deadline = Instant::now() + START_TIMEOUT;
        // Prebuffer first 20 ms; the producer continues filling the bounded queue.
        let mut first = loop {
            if cancelled(request) || Instant::now() >= deadline {
                stats.stop(); return Err(if cancelled(request) { "Cancelled" } else { "No PCM within 8 seconds" }.into());
            }
            match rx.recv_timeout(Duration::from_millis(20)) {
                Ok(block) => break block,
                Err(mpsc::RecvTimeoutError::Timeout) => {},
                Err(mpsc::RecvTimeoutError::Disconnected) => {
                    let detail = stats.error.lock().ok().and_then(|e| e.clone()).unwrap_or_else(|| "Empty PCM stream".into());
                    stats.stop(); return Err(detail);
                }
            }
        };
        // Accumulate up to 100 ms, but accept short clips and don't delay
        // an already viable stream by more than 100 ms.
        let prebuffer_deadline=Instant::now()+Duration::from_millis(100);
        while first.len()<BLOCK_BYTES/2*5 && Instant::now()<prebuffer_deadline {
            if cancelled(request){stats.stop();return Err("Cancelled".into());}
            match rx.recv_timeout(Duration::from_millis(10)){
                Ok(block)=>first.extend(block),
                Err(mpsc::RecvTimeoutError::Timeout)=>{},
                Err(mpsc::RecvTimeoutError::Disconnected)=>break,
            }
        }
        let remaining = duration.map(|d| d.saturating_sub(Duration::from_secs_f32(offset.max(0.0))).div_f32(tempo));
        Ok(Self { rx, block: first, index: 0, silence_right: false, duration: remaining, stats })
    }
}
impl Iterator for StreamSource {
    type Item = f32;
    fn next(&mut self) -> Option<f32> {
        if self.stats.stopped() { return None; }
        if self.silence_right { self.silence_right = false; return Some(0.0); }
        if self.index == self.block.len() {
            match self.rx.try_recv() {
                Ok(block) => { self.block = block; self.index = 0; }
                Err(TryRecvError::Disconnected) => return None,
                Err(TryRecvError::Empty) => {
                    self.stats.starvation_frames.fetch_add(1, Ordering::Relaxed);
                    self.silence_right = true;
                    return Some(0.0);
                }
            }
        }
        let sample = self.block[self.index];
        self.index += 1;
        self.stats.consumed_samples.fetch_add(1, Ordering::Relaxed);
        Some(sample as f32 / 32768.0)
    }
}
impl Source for StreamSource {
    fn current_frame_len(&self) -> Option<usize> { None }
    fn channels(&self) -> u16 { CHANNELS }
    fn sample_rate(&self) -> u32 { RATE }
    fn total_duration(&self) -> Option<Duration> { self.duration }
}
impl Drop for StreamSource { fn drop(&mut self) { self.stats.stop(); } }

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn starvation_preserves_stereo_and_counts() {
        let (tx, rx) = mpsc::sync_channel(1);
        let stats = Arc::new(Stats::default());
        let mut s = StreamSource { rx, block: vec![], index:0, silence_right:false, duration:None, stats:stats.clone() };
        assert_eq!(s.next(), Some(0.0));
        tx.send(vec![16384, -16384]).unwrap();
        assert_eq!(s.next(), Some(0.0));
        assert_eq!(s.next(), Some(0.5));
        assert_eq!(s.next(), Some(-0.5));
        drop(tx); assert_eq!(s.next(), None);
        assert_eq!(stats.starvation_frames.load(Ordering::Relaxed), 1);
    }
    #[test]
    fn bounded_producer_cancels_when_queue_full() {
        let (tx, _rx) = mpsc::sync_channel(1);
        let stats = Arc::new(Stats::default());
        let worker = stats.clone();
        let t = thread::spawn(move || produce(io::Cursor::new(vec![0u8; BLOCK_BYTES*5]), tx, worker));
        thread::sleep(Duration::from_millis(30));
        stats.stop(); t.join().unwrap();
    }
}
