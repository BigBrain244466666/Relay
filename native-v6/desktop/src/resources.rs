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
