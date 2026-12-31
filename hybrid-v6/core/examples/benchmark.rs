use relay_core::{Library, Track};
use std::{hint::black_box, time::Instant};
fn main() {
    for count in [100, 250, 1000, 5000, 10000] {
        let start = Instant::now();
        let lib = Library { tracks: (0..count).map(|i| Track::new(i.to_string(), format!("{i}.wav").into(), format!("Track {i:05}"), format!("Artist {}", i%150))).collect(), warnings: vec![] };
        let build = start.elapsed();
        let mut times = Vec::new();
        for i in 0..1000 {
            let t = Instant::now();
            black_box(lib.search(&format!("artist {}", i%150)));
            times.push(t.elapsed().as_secs_f64()*1000.0);
        }
        times.sort_by(f64::total_cmp);
        println!("tracks={count} build_ms={:.3} median_ms={:.3} p95_ms={:.3} p99_ms={:.3}", build.as_secs_f64()*1000.0, times[499],times[949],times[989]);
    }
}
