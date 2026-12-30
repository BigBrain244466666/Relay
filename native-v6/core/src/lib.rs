//! Shared library primitives. No system writes, UI, network or audio-device dependencies.
use std::{collections::HashSet, fs, path::{Path, PathBuf}};

#[derive(Clone, Debug)]
pub struct Track {
    pub id: String,
    pub path: PathBuf,
    pub title: String,
    pub artist: String,
    pub search_key: String,
}
impl Track {
    pub fn new(id: String, path: PathBuf, title: String, artist: String) -> Self {
        let search_key = format!("{title} {artist}").to_lowercase();
        Self { id, path, title, artist, search_key }
    }
}
#[derive(Default, Debug)]
pub struct Library {
    pub tracks: Vec<Track>,
    pub warnings: Vec<String>,
}
impl Library {
    pub fn scan(root: &Path) -> std::io::Result<Self> {
        if !root.is_dir() { return Err(std::io::Error::new(std::io::ErrorKind::InvalidInput,"Choose a directory")); }
        let mut out = Self::default();
        let mut dirs = vec![root.canonicalize()?];
        let mut visited = HashSet::new();
        while let Some(dir) = dirs.pop() {
            if !visited.insert(dir.clone()) { continue; }
            let entries = match fs::read_dir(&dir) {
                Ok(v) => v,
                Err(e) => { out.warnings.push(format!("{}: {e}", dir.display())); continue; }
            };
            for entry in entries {
                let entry = match entry {
                    Ok(v) => v,
                    Err(e) => { out.warnings.push(e.to_string()); continue; }
                };
                let kind = match entry.file_type() { Ok(v) => v, Err(_) => continue };
                // Do not follow symbolic links, junctions or other reparse points.
                if kind.is_symlink() { continue; }
                #[cfg(windows)]
                {
                    use std::os::windows::fs::MetadataExt;
                    if fs::symlink_metadata(entry.path()).map(|m| m.file_attributes() & 0x400 != 0).unwrap_or(true) { continue; }
                }
                let path = entry.path();
                if kind.is_dir() { dirs.push(path); }
                else if kind.is_file() && is_audio(&path) {
                    let title = path.file_stem().unwrap_or_default().to_string_lossy().into_owned();
                    out.tracks.push(Track::new(path.to_string_lossy().into_owned(), path, title, String::new()));
                }
            }
        }
        out.tracks.sort_by(|a,b| a.search_key.cmp(&b.search_key).then(a.path.cmp(&b.path)));
        Ok(out)
    }
    pub fn search(&self, query: &str) -> Vec<usize> {
        let query = query.to_lowercase();
        let words: Vec<_> = query.split_whitespace().collect();
        self.tracks.iter().enumerate().filter_map(|(i,t)|
            words.iter().all(|word| t.search_key.contains(word)).then_some(i)).collect()
    }
}
fn is_audio(path: &Path) -> bool {
    path.extension().and_then(|v| v.to_str()).map(|v|
        matches!(v.to_ascii_lowercase().as_str(), "mp3"|"wav"|"flac"|"ogg"|"m4a"|"aac"|"opus"|"audio"))
        .unwrap_or(false)
}

#[derive(Default)]
pub struct Queue { items: Vec<usize>, cursor: Option<usize> }
impl Queue {
    pub fn replace(&mut self, items: Vec<usize>, selected: usize) -> Option<usize> {
        self.cursor = items.iter().position(|i| *i == selected);
        self.items = items;
        self.current()
    }
    pub fn current(&self) -> Option<usize> { self.cursor.and_then(|i| self.items.get(i).copied()) }
    pub fn advance(&mut self) -> Option<usize> {
        let next = self.cursor?.checked_add(1)?;
        if next >= self.items.len() { return None; }
        self.cursor = Some(next); self.current()
    }
    pub fn previous(&mut self) -> Option<usize> {
        self.cursor = Some(self.cursor?.saturating_sub(1)); self.current()
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn search_is_case_insensitive_and_tokenized() {
        let l = Library { tracks: vec![Track::new("a".into(), "a.wav".into(), "Night Drive".into(), "Victor".into()), Track::new("b".into(), "b.wav".into(), "Day".into(), "Other".into())], warnings: vec![] };
        assert_eq!(l.search("VICTOR night"), vec![0]);
        assert_eq!(l.search(""), vec![0,1]);
        assert!(l.search("missing").is_empty());
    }
    #[test] fn queue_preserves_order_and_boundary() {
        let mut q = Queue::default();
        assert_eq!(q.replace(vec![4,2,7], 2), Some(2));
        assert_eq!(q.advance(), Some(7));
        assert_eq!(q.advance(), None);
        assert_eq!(q.previous(), Some(2));
        assert_eq!(q.previous(), Some(4));
        assert_eq!(q.previous(), Some(4));
    }
    #[test] fn unknown_selection_is_empty() {
        let mut q = Queue::default();
        assert_eq!(q.replace(vec![1], 9), None);
        assert_eq!(q.advance(), None);
    }
}
