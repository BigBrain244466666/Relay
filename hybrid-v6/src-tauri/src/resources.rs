 //! Sample only decoder subprocesses started by Relay; never scan other processes.
use std::{collections::HashMap,sync::{Mutex,OnceLock}};
static ACTIVE:OnceLock<Mutex<HashMap<u32,&'static str>>>=OnceLock::new();
fn active()->&'static Mutex<HashMap<u32,&'static str>>{ACTIVE.get_or_init(||Mutex::new(HashMap::new()))}
pub struct Guard(u32);
impl Guard{pub fn new(pid:u32,kind:&'static str)->Self{if let Ok(mut a)=active().lock(){a.insert(pid,kind);}Self(pid)}}
impl Drop for Guard{fn drop(&mut self){if let Ok(mut a)=active().lock(){a.remove(&self.0);}}}
#[derive(Clone,Copy,Debug)]
pub struct Usage{pub pid:u32,pub kind:&'static str,pub working:u64,pub private:u64,pub ticks:u64}
pub fn snapshot()->(usize,Vec<Usage>){
    let list=active().lock().map(|a|a.iter().map(|(&p,&k)|(p,k)).collect::<Vec<_>>()).unwrap_or_default();
    let rows=list.iter().filter_map(|&(pid,kind)|process(pid,kind)).collect();(list.len(),rows)
}
#[cfg(windows)]
fn process(pid:u32,kind:&'static str)->Option<Usage>{
    use std::ffi::c_void;
    #[repr(C)]struct FileTime{low:u32,high:u32}
    #[repr(C)]struct Counters{cb:u32,page_fault:u32,peak_working:usize,working:usize,peak_paged:usize,paged:usize,peak_nonpaged:usize,nonpaged:usize,pagefile:usize,peak_pagefile:usize,private:usize}
    #[link(name="kernel32")]extern "system"{
        fn OpenProcess(access:u32,inherit:i32,pid:u32)->*mut c_void;
        fn CloseHandle(h:*mut c_void)->i32;
        fn GetProcessTimes(h:*mut c_void,c:*mut FileTime,e:*mut FileTime,k:*mut FileTime,u:*mut FileTime)->i32;
    }
    #[link(name="psapi")]extern "system"{fn GetProcessMemoryInfo(h:*mut c_void,counters:*mut Counters,size:u32)->i32;}
    unsafe{
        let h=OpenProcess(0x0410,0,pid);if h.is_null(){return None}
        let mut m:Counters=std::mem::zeroed();m.cb=std::mem::size_of::<Counters>() as u32;let cb=m.cb;
        let mut c:FileTime=std::mem::zeroed();let mut e:FileTime=std::mem::zeroed();let mut k:FileTime=std::mem::zeroed();let mut u:FileTime=std::mem::zeroed();
        let ok=GetProcessMemoryInfo(h,&mut m,cb)!=0&&GetProcessTimes(h,&mut c,&mut e,&mut k,&mut u)!=0;let _=CloseHandle(h);
        let ticks=|t:FileTime|((t.high as u64)<<32)|t.low as u64;
        ok.then(||Usage{pid,kind,working:m.working as u64,private:m.private as u64,ticks:ticks(k)+ticks(u)})
    }
}
#[cfg(not(windows))]
fn process(_pid:u32,_kind:&'static str)->Option<Usage>{None}
#[cfg(test)]mod tests{use super::*;#[test]fn registry_guard_retires(){let g=Guard::new(999999,"test");assert!(active().lock().unwrap().contains_key(&999999));drop(g);assert!(!active().lock().unwrap().contains_key(&999999));}}
use std::time::Instant;
use std::collections::{HashSet,VecDeque};
use serde_json::{Value,json};
#[cfg(windows)]
fn process_list()->Option<Vec<(u32,u32,String)>>{
    use std::ffi::c_void;
    #[repr(C)]struct Entry { size:u32,usage:u32,pid:u32,heap:usize,module:u32,threads:u32,parent:u32,priority:i32,flags:u32,exe:[u16;260] }
    #[link(name="kernel32")]extern "system"{
        fn CreateToolhelp32Snapshot(flags:u32,pid:u32)->*mut c_void;
        fn Process32FirstW(handle:*mut c_void,e:*mut Entry)->i32;
        fn Process32NextW(handle:*mut c_void,e:*mut Entry)->i32;
        fn CloseHandle(handle:*mut c_void)->i32;
    }
    unsafe{
        let h=CreateToolhelp32Snapshot(2,0);if h as isize == -1{return None}
        let mut e:Entry=std::mem::zeroed();e.size=std::mem::size_of::<Entry>() as u32;
        let mut rows=Vec::new();let mut ok=Process32FirstW(h,&mut e);
        if ok==0{CloseHandle(h);return None}
        while ok!=0{let end=e.exe.iter().position(|x|*x==0).unwrap_or(260);rows.push((e.pid,e.parent,String::from_utf16_lossy(&e.exe[..end])));ok=Process32NextW(h,&mut e);}
        CloseHandle(h);Some(rows)
    }
}
#[cfg(not(windows))]fn process_list()->Option<Vec<(u32,u32,String)>>{None}
fn descendants(root:u32,rows:&[(u32,u32,String)])->HashSet<u32>{
    let mut set=HashSet::from([root]);
    loop{let n=set.len();for (pid,parent,_) in rows{if set.contains(parent){set.insert(*pid);}}if n==set.len(){break}}
    set
}
pub struct TreeHistory {start:Instant,last:Option<Instant>,prev:HashMap<u32,u64>,samples:VecDeque<Value>,dropped:u64}
impl TreeHistory{
    pub fn new()->Self{Self{start:Instant::now(),last:None,prev:HashMap::new(),samples:VecDeque::new(),dropped:0}}
    pub fn sample(&mut self,state:&str,starvation:u64){
        let now=Instant::now();if self.last.is_some_and(|t|now.duration_since(t).as_secs_f64()<1.0){return}
        let root=std::process::id();
        let listed=process_list();let mut pids=listed.as_ref().map(|r|descendants(root,r)).unwrap_or_else(||HashSet::from([root]));
        let registered=active().lock().map(|a|a.keys().copied().collect::<Vec<_>>()).unwrap_or_default();
        pids.extend(registered.iter().copied());let mut rows=Vec::new();let mut cur=HashMap::new();let mut working=0u64;let mut private=0u64;
        for pid in &pids{let kind=if *pid==root{"host"}else if registered.contains(pid){"decoder"}else{"descendant"};
            let label=listed.as_ref().and_then(|v|v.iter().find(|r|r.0==*pid)).map(|r|r.2.as_str());
            if let Some(u)=process(*pid,kind){working=working.saturating_add(u.working);private=private.saturating_add(u.private);cur.insert(*pid,u.ticks);
                rows.push(json!({"pid":pid,"kind":kind,"exe":label,"working_set":u.working,"private_commit":u.private,"cpu_100ns":u.ticks}));}
        }
        let cpu=self.last.and_then(|t|{if cur.is_empty()||cur.len()!=self.prev.len()||cur.len()!=pids.len()||!cur.keys().all(|p|self.prev.contains_key(p)){return None}
            let delta=cur.iter().try_fold(0u64,|sum,(p,v)|v.checked_sub(*self.prev.get(p)?).map(|d|sum.saturating_add(d)))?;
            Some(delta as f64/1e7/now.duration_since(t).as_secs_f64()*100.0/std::thread::available_parallelism().map(|x|x.get()).unwrap_or(1) as f64)
        });
        self.prev=cur;self.last=Some(now);if self.samples.len()==3600{self.samples.pop_front();self.dropped+=1;}
        let complete=listed.is_some()&&rows.len()==pids.len();
        let totals=if rows.is_empty(){Value::Null}else{json!({"working_set_sum":working,"private_commit_sum":private})};
        self.samples.push_back(json!({"elapsed_ms":self.start.elapsed().as_millis() as u64,"state":state,"expected":pids.len(),"sampled":rows.len(),"complete":complete,"totals":totals,"cpu_machine_percent":cpu,"starvation_frames":starvation,"processes":rows}));
    }
    pub fn report(&self)->Value{json!({"version":"6.0.0-alpha.2.2","scope":"host + observed descendants + registered decoder children; shared working pages can be counted twice; short-lived or unrelated shared WebView processes may be missed","sample_interval_ms":1000,"dropped_samples":self.dropped,"samples":self.samples})}
}
#[cfg(test)]mod tree_tests{use super::*;#[test]fn descendants_exclude_unrelated(){let rows=vec![(4,3,"child".into()),(3,1,"browser".into()),(2,8,"other".into()),(1,9,"host".into())];assert_eq!(descendants(1,&rows),HashSet::from([1,3,4]));}}
