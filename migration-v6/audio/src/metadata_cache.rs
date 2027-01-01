use std::{path::Path,time::UNIX_EPOCH};
use rusqlite::{Connection,params,OptionalExtension};
use serde_json::{json,Value};
const LIMIT:i64=2048;
fn parse(path:&Path)->Value{
 let id=path.to_string_lossy().into_owned();
 let title=path.file_stem().unwrap_or_default().to_string_lossy().into_owned();
 let mut t=relay_core::Track::new(id,path.to_owned(),title,String::new());
 crate::metadata::enrich(&mut t);
 json!({"title":t.title,"artist":t.artist,"album":t.album,"duration":crate::metadata::duration(path).map(|d|d.as_secs_f64())})
}
fn cached(db:&mut Connection,path:&Path,size:i64,modified:&str,build:impl FnOnce()->Value)->Result<Value,String>{
 db.execute_batch("PRAGMA busy_timeout=500; CREATE TABLE IF NOT EXISTS native_metadata(path TEXT PRIMARY KEY, bytes INTEGER NOT NULL, modified TEXT NOT NULL, payload TEXT NOT NULL, touched INTEGER NOT NULL);").map_err(|e|e.to_string())?;
 let key_owned=path.to_string_lossy();let key:&str=key_owned.as_ref();
 let result:Option<String>=db.query_row("SELECT payload FROM native_metadata WHERE path=?1 AND bytes=?2 AND modified=?3",params![key,size,modified],|r|r.get(0)).optional().map_err(|e|e.to_string())?;
 let tx=db.transaction().map_err(|e|e.to_string())?;
 let v=result.and_then(|s|serde_json::from_str::<Value>(&s).ok());
 let value=match v{Some(v)=>v,None=>build()};
 tx.execute("INSERT OR REPLACE INTO native_metadata VALUES (?1,?2,?3,?4,(SELECT COALESCE(MAX(touched),0)+1 FROM native_metadata))",params![key,size,modified,value.to_string()]).map_err(|e|e.to_string())?;
 tx.execute("DELETE FROM native_metadata WHERE path IN (SELECT path FROM native_metadata ORDER BY touched DESC LIMIT -1 OFFSET ?1)",[LIMIT]).map_err(|e|e.to_string())?;
 tx.commit().map_err(|e|e.to_string())?;
 Ok(value)
}
pub fn lookup(path:&Path)->Value{
 let Some(db_path)=std::env::var_os("RELAY_NATIVE_CACHE_DB") else{return parse(path)};
 let Ok(stat)=std::fs::metadata(path) else{return parse(path)};
 let Some(modified)=stat.modified().ok().and_then(|t|t.duration_since(UNIX_EPOCH).ok()).map(|d|d.as_nanos().to_string()) else{return parse(path)};
 let Ok(mut db)=Connection::open(db_path) else{return parse(path)};
 cached(&mut db,path,stat.len().min(i64::MAX as u64) as i64,&modified,||parse(path)).unwrap_or_else(|_|parse(path))
}
#[cfg(test)]mod tests{
 use super::*;
 #[test]fn hits_invalidate_and_bound(){
  let mut db=Connection::open_in_memory().unwrap();let p=Path::new("one.wav");
  assert_eq!(cached(&mut db,p,1,"a",||json!({"title":"one"})).unwrap()["title"],"one");
  assert_eq!(cached(&mut db,p,1,"a",||panic!("cache miss")).unwrap()["title"],"one");
  assert_eq!(cached(&mut db,p,2,"a",||json!({"title":"two"})).unwrap()["title"],"two");
  for i in 0..2050{let name=format!("{i}.wav");cached(&mut db,Path::new(&name),1,"a",||json!({})).unwrap();}
  let count:i64=db.query_row("SELECT COUNT(*) FROM native_metadata",[],|r|r.get(0)).unwrap();assert_eq!(count,LIMIT);
 }
}
