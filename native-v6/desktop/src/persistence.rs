use relay_core::{Library,Track};
use rusqlite::{Connection,params};
use std::path::PathBuf;
pub struct Store(Connection);
impl Store {
    pub fn open()->Result<Self,String>{
        let base=std::env::var_os("LOCALAPPDATA").map(PathBuf::from).ok_or("LOCALAPPDATA unavailable")?;
        let dir=base.join("RelayNativeAlpha");
        std::fs::create_dir_all(&dir).map_err(|e|e.to_string())?;
        Self::init(Connection::open(dir.join("library.sqlite")).map_err(|e|e.to_string())?)
    }
    fn init(c:Connection)->Result<Self,String>{
        c.busy_timeout(std::time::Duration::from_secs(2)).map_err(|e|e.to_string())?;
        c.execute_batch("CREATE TABLE IF NOT EXISTS tracks (seq INTEGER PRIMARY KEY, path TEXT NOT NULL UNIQUE, id TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL);").map_err(|e|e.to_string())?;
        Ok(Self(c))
    }
    pub fn load(&self)->Result<Library,String>{
        let mut stmt=self.0.prepare("SELECT path,id,title,artist,album FROM tracks ORDER BY seq").map_err(|e|e.to_string())?;
        let rows=stmt.query_map([],|r|{
            let mut t=Track::new(r.get(1)?,PathBuf::from(r.get::<_,String>(0)?),r.get(2)?,r.get(3)?);
            t.album=r.get(4)?;t.refresh_search();Ok(t)
        }).map_err(|e|e.to_string())?;
        let tracks=rows.collect::<Result<Vec<_>,_>>().map_err(|e|e.to_string())?;
        Ok(Library{tracks,warnings:vec![]})
    }
    pub fn save(&mut self,tracks:&[Track])->Result<(),String>{
        let tx=self.0.transaction().map_err(|e|e.to_string())?;
        for t in tracks{
            let path=t.path.to_str().ok_or("Path cannot be represented as UTF-8")?;
            tx.execute("INSERT OR IGNORE INTO tracks(path,id,title,artist,album) VALUES (?1,?2,?3,?4,?5)",params![path,t.id,t.title,t.artist,t.album]).map_err(|e|e.to_string())?;
        }
        tx.commit().map_err(|e|e.to_string())
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test] fn persistence_roundtrip_and_dedup(){
        let dir=tempfile::tempdir().unwrap();
        let path=dir.path().join("library.sqlite");
        let mut db=Store::init(Connection::open(&path).unwrap()).unwrap();
        let mut t=Track::new("id".into(),PathBuf::from("music/track.webm"),"Title".into(),"Artist".into());
        t.album="Album".into();t.refresh_search();
        db.save(&[t.clone(),t]).unwrap();drop(db);
        let lib=Store::init(Connection::open(path).unwrap()).unwrap().load().unwrap();
        assert_eq!(lib.tracks.len(),1);assert_eq!(lib.tracks[0].id,"id");assert_eq!(lib.search("album artist"),vec![0]);
    }
}
