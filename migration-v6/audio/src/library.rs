//! Read-only saved-library projection; Python retains path validation and all writes.
use rusqlite::{Connection,OpenFlags};
use serde_json::{json,Value};
const MAX_BYTES:usize=8*1024*1024;
fn list(db:&Connection)->Result<Vec<Value>,String>{
    let mut stmt=db.prepare("SELECT id,filename,sha,size,mime,metadata,used FROM tracks ORDER BY used DESC LIMIT 50001").map_err(|e|e.to_string())?;
    let mut rows=stmt.query([]).map_err(|e|e.to_string())?;
    let mut result=Vec::new();let mut bytes=0usize;
    while let Some(row)=rows.next().map_err(|e|e.to_string())?{
        let get=|i|row.get::<_,String>(i).map_err(|e|e.to_string());
        let id=get(0)?;let filename=get(1)?;let sha=get(2)?;
        let size:i64=row.get(3).map_err(|e|e.to_string())?;let mime=get(4)?;let metadata=get(5)?;
        let used:f64=row.get(6).map_err(|e|e.to_string())?;
        let track:Value=serde_json::from_str(&metadata).map_err(|e|e.to_string())?;
        let v=json!([id,filename,sha,size,mime,track,used]);
        bytes=bytes.saturating_add(v.to_string().len()+1);
        if bytes>MAX_BYTES||result.len()>=50000{return Err("Library projection exceeds limit; use legacy".into())}
        result.push(v);
    }
    Ok(result)
}
pub fn run()->Result<(),String>{
    let path=std::env::args_os().nth(2).ok_or("Missing database")?;
    let db=Connection::open_with_flags(path,OpenFlags::SQLITE_OPEN_READ_ONLY).map_err(|e|e.to_string())?;
    db.busy_timeout(std::time::Duration::from_millis(500)).map_err(|e|e.to_string())?;
    println!("{}",json!({"ok":true,"rows":list(&db)?}));Ok(())
}
#[cfg(test)]mod tests{
 use super::*;
 #[test]fn projects_order_and_json(){
  let db=Connection::open_in_memory().unwrap();
  db.execute_batch("CREATE TABLE tracks(id TEXT,filename TEXT,sha TEXT,size INTEGER,mime TEXT,metadata TEXT,used REAL); INSERT INTO tracks VALUES('a','a','a',1,'audio/wav','{}',1),('b','b','b',2,'audio/wav','{}',2);").unwrap();
  let rows=list(&db).unwrap();assert_eq!(rows.len(),2);assert_eq!(rows[0][0],"b");assert_eq!(rows[0][3],2);
 }
}
