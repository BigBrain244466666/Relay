use relay_core::{Library,Track};
use rusqlite::{Connection,params};
use std::path::PathBuf;
pub struct Store(Connection);
impl Store {
    pub fn open()->Result<Self,String>{
        let base=std::env::var_os("LOCALAPPDATA").map(PathBuf::from).ok_or("LOCALAPPDATA unavailable")?;
        let dir=base.join("RelayHybridAlpha");
        std::fs::create_dir_all(&dir).map_err(|e|e.to_string())?;
        Self::init(Connection::open(dir.join("library.sqlite")).map_err(|e|e.to_string())?)
    }
    pub fn read_native()->Result<(Library,crate::session::Session),String>{
        let base=std::env::var_os("LOCALAPPDATA").map(PathBuf::from).ok_or("LOCALAPPDATA unavailable")?;
        let c=Connection::open_with_flags(base.join("RelayNativeAlpha/library.sqlite"),rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY).map_err(|e|e.to_string())?;
        let store=Self(c);Ok((store.load()?,store.load_session()?))
    }
    pub fn import_snapshot(&mut self,lib:&Library,session:&crate::session::Session)->Result<(),String>{
        let payload=serde_json::to_string(session).map_err(|e|e.to_string())?;
        let tx=self.0.transaction().map_err(|e|e.to_string())?;
        for t in &lib.tracks{
            let path=t.path.to_str().ok_or("Path cannot be represented as UTF-8")?;
            tx.execute("INSERT OR IGNORE INTO tracks(path,id,title,artist,album) VALUES (?1,?2,?3,?4,?5)",params![path,t.id,t.title,t.artist,t.album]).map_err(|e|e.to_string())?;
        }
        tx.execute("INSERT INTO native_session(slot,payload) VALUES (1,?1) ON CONFLICT(slot) DO UPDATE SET payload=excluded.payload",params![payload]).map_err(|e|e.to_string())?;
        tx.commit().map_err(|e|e.to_string())
    }
    fn init(c:Connection)->Result<Self,String>{
        c.busy_timeout(std::time::Duration::from_secs(2)).map_err(|e|e.to_string())?;
        c.execute_batch("CREATE TABLE IF NOT EXISTS tracks (seq INTEGER PRIMARY KEY, path TEXT NOT NULL UNIQUE, id TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL); CREATE TABLE IF NOT EXISTS native_session (slot INTEGER PRIMARY KEY CHECK(slot=1), payload TEXT NOT NULL);").map_err(|e|e.to_string())?;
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
    pub fn load_session(&self)->Result<crate::session::Session,String>{
        use rusqlite::OptionalExtension;
        let payload:Option<String>=self.0.query_row("SELECT payload FROM native_session WHERE slot=1",[],|r|r.get(0)).optional().map_err(|e|e.to_string())?;
        let mut session=match payload{Some(s)=>serde_json::from_str::<crate::session::Session>(&s).map_err(|e|e.to_string())?,None=>Default::default()};
        session.normalize();Ok(session)
    }
    pub fn save_session(&mut self,s:&crate::session::Session)->Result<(),String>{
        let payload=serde_json::to_string(s).map_err(|e|e.to_string())?;
        self.0.execute("INSERT INTO native_session(slot,payload) VALUES (1,?1) ON CONFLICT(slot) DO UPDATE SET payload=excluded.payload",params![payload]).map_err(|e|e.to_string())?;Ok(())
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
    #[test]fn session_roundtrip_without_touching_tracks(){
        let dir=tempfile::tempdir().unwrap();let path=dir.path().join("library.sqlite");
        let mut db=Store::init(Connection::open(&path).unwrap()).unwrap();
        let t=Track::new("id".into(),"a.wav".into(),"Title".into(),"Artist".into());db.save(&[t]).unwrap();
        let mut s=db.load_session().unwrap();s.light=true;s.favorites.insert("a.wav".into());s.new_playlist("Mix").unwrap();s.playlists[0].tracks.push("a.wav".into());db.save_session(&s).unwrap();drop(db);
        let db=Store::init(Connection::open(path).unwrap()).unwrap();let s=db.load_session().unwrap();assert!(s.light);assert!(s.favorites.contains(&PathBuf::from("a.wav")));assert_eq!(s.playlists[0].tracks.len(),1);assert_eq!(db.load().unwrap().tracks.len(),1);
    }

}
