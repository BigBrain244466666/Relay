//! Shared library primitives. No system writes, UI, network or audio-device dependencies.
use std::{collections::HashSet, fs, path::{Path, PathBuf}};

#[derive(Clone, Debug)]
pub struct Track {
    pub id: String,
    pub path: PathBuf,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub search_key: String,
}
impl Track {
    pub fn new(id: String, path: PathBuf, title: String, artist: String) -> Self {
        let search_key = format!("{title} {artist}").to_lowercase();
        Self { id, path, title, artist, album:String::new(), search_key }
    }
    pub fn refresh_search(&mut self){self.search_key=format!("{} {} {}",self.title,self.artist,self.album).to_lowercase();}
}
#[derive(Default, Debug)]
pub struct Library {
    pub tracks: Vec<Track>,
    pub warnings: Vec<String>,
}
impl Library {
    /// Add explicit file or directory inputs without moving or copying audio.
    pub fn from_paths(paths: &[PathBuf]) -> Self {
        let mut out=Self::default();
        for path in paths {
            if path.is_dir() {
                match Self::scan(path) {
                    Ok(mut lib)=>{if lib.tracks.is_empty(){out.warnings.push(format!("No supported audio found in {}",path.display()));} out.tracks.append(&mut lib.tracks);out.warnings.append(&mut lib.warnings);}
                    Err(e)=>out.warnings.push(format!("{}: {e}",path.display())),
                }
            } else if path.is_file() && is_audio(path) {
                match path.canonicalize() {
                    Ok(path)=>{
                        let title=path.file_stem().unwrap_or_default().to_string_lossy().into_owned();
                        out.tracks.push(Track::new(path.to_string_lossy().into_owned(),path,title,String::new()));
                    }
                    Err(e)=>out.warnings.push(format!("{}: {e}",path.display())),
                }
            } else {out.warnings.push(format!("Not a supported audio file or folder: {}",path.display()));}
        }
        let mut seen=HashSet::new();
        out.tracks.retain(|t|seen.insert(t.path.clone()));
        out
    }
    /// Append only: existing positional track indices and active queue remain valid.
    pub fn merge(&mut self, incoming: Self) -> usize {
        let mut seen: HashSet<PathBuf>=self.tracks.iter().map(|t|t.path.clone()).collect();
        let before=self.tracks.len();
        for t in incoming.tracks {if seen.insert(t.path.clone()){self.tracks.push(t);}}
        self.warnings.extend(incoming.warnings);
        self.tracks.len()-before
    }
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
pub fn is_audio(path: &Path) -> bool {
    path.extension().and_then(|v| v.to_str()).map(|v|
        matches!(v.to_ascii_lowercase().as_str(), "mp3"|"wav"|"flac"|"ogg"|"m4a"|"aac"|"opus"|"audio"|"webm"|"mkv"|"mka"|"mp4"))
        .unwrap_or(false)
}

#[derive(Default,Clone)]
pub struct Queue { items: Vec<usize>, cursor: Option<usize> }
impl Queue {
    pub fn replace(&mut self, items: Vec<usize>, selected: usize) -> Option<usize> {
        self.cursor = items.iter().position(|i| *i == selected);
        self.items = items;
        self.current()
    }
    pub fn items(&self)->&[usize]{&self.items}
    pub fn upcoming(&self)->&[usize]{self.cursor.and_then(|i|self.items.get(i+1..)).unwrap_or(&[])}
    pub fn append(&mut self,item:usize){if !self.items.contains(&item){self.items.push(item);if self.cursor.is_none(){self.cursor=Some(0);}}}
    pub fn remove(&mut self,item:usize){
        if let Some(i)=self.items.iter().position(|&x|x==item){
            if self.cursor==Some(i){return;}
            self.items.remove(i);if let Some(c)=self.cursor{if i<c{self.cursor=Some(c-1);}}
        }
    }
    pub fn move_item(&mut self,item:usize,delta:isize){
        if let Some(i)=self.items.iter().position(|&x|x==item){
            let j=(i as isize+delta).clamp(0,self.items.len().saturating_sub(1) as isize) as usize;
            self.items.swap(i,j);if self.cursor==Some(i){self.cursor=Some(j);}else if self.cursor==Some(j){self.cursor=Some(i);}
        }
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
    #[test] fn queue_edits_keep_current(){let mut q=Queue::default();q.replace(vec![1,2,3],2);q.append(4);q.move_item(2,1);assert_eq!(q.current(),Some(2));q.remove(1);assert_eq!(q.items(),&[3,2,4]);assert_eq!(q.upcoming(),&[4]);q.remove(2);assert_eq!(q.current(),Some(2));}
    #[test] fn unknown_selection_is_empty() {
        let mut q = Queue::default();
        assert_eq!(q.replace(vec![1], 9), None);
        assert_eq!(q.advance(), None);
    }
    #[test] fn folder_files_mixed_duplicates_and_invalid_paths() {
        use std::time::{SystemTime,UNIX_EPOCH};
        let root=std::env::temp_dir().join(format!("relay-import-{}-{}",std::process::id(),SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_nanos()));
        let nested=root.join("nested");
        fs::create_dir_all(&nested).unwrap();
        let a=root.join("a.MP3");let b=nested.join("B.wav");
        fs::write(&a,b"fixture").unwrap();fs::write(&b,b"fixture").unwrap();
        let unsupported=root.join("note.txt"); fs::write(&unsupported,b"fixture").unwrap();
        let lib=Library::from_paths(&[a.clone(),root.clone(),b.clone(),unsupported,root.join("missing.mp3")]);
        assert_eq!(lib.tracks.len(),2);
        assert_eq!(lib.warnings.len(),2);
        let mut existing=Library::from_paths(&[b.clone()]);
        let old=existing.tracks[0].path.clone();
        assert_eq!(existing.merge(lib),1);
        assert_eq!(existing.tracks[0].path,old);
        assert_eq!(existing.search("a").len(),1);
        assert_eq!(fs::read(a).unwrap(),b"fixture");
        fs::remove_dir_all(root).unwrap();
    }
}
