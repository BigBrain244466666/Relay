use serde::{Deserialize,Serialize};
use std::{collections::{HashMap,HashSet},path::PathBuf};
use relay_core::{Library,Queue};

#[derive(Clone,Debug,Serialize,Deserialize,Default)]
pub struct Playlist { pub name:String, pub tracks:Vec<PathBuf> }
#[derive(Clone,Debug,Serialize,Deserialize)]
#[serde(default)]
pub struct Session {
    pub favorites:HashSet<PathBuf>,pub playlists:Vec<Playlist>,pub queue:Vec<PathBuf>,pub current:Option<PathBuf>,
    pub light:bool,pub adaptive:bool,pub left:bool,pub right:bool,pub halo:bool,pub volume:f32,pub shuffle:bool,pub repeat:u8,
}
impl Default for Session {fn default()->Self{Self{favorites:HashSet::new(),playlists:vec![],queue:vec![],current:None,light:false,adaptive:true,left:true,right:true,halo:true,volume:0.2,shuffle:false,repeat:0}}}
impl Session {
    pub fn normalize(&mut self){self.volume=if self.volume.is_finite(){self.volume.clamp(0.0,1.0)}else{0.2};self.repeat=self.repeat.min(2);}
    pub fn restore_queue(&self,lib:&Library)->Queue{
        let map:HashMap<_,_>=lib.tracks.iter().enumerate().map(|(i,t)|(&t.path,i)).collect();
        let items=self.queue.iter().filter_map(|p|map.get(p).copied()).collect::<Vec<_>>();
        let current=self.current.as_ref().and_then(|p|map.get(p).copied()).filter(|i|items.contains(i)).or_else(||items.first().copied());
        let mut q=Queue::default();if let Some(i)=current{q.replace(items,i);}q
    }
    pub fn remember_queue(&mut self,q:&Queue,lib:&Library){
        self.queue=q.items().iter().filter_map(|&i|lib.tracks.get(i).map(|t|t.path.clone())).collect();
        self.current=q.current().and_then(|i|lib.tracks.get(i)).map(|t|t.path.clone());
    }
    pub fn new_playlist(&mut self,name:&str)->Result<usize,String>{
        let name:String=name.trim().chars().take(100).collect();if name.is_empty(){return Err("Enter a playlist name.".into())}
        if self.playlists.iter().any(|p|p.name.eq_ignore_ascii_case(&name)){return Err("A playlist with that name already exists.".into())}
        self.playlists.push(Playlist{name,tracks:vec![]});Ok(self.playlists.len()-1)
    }
}
pub fn shuffled(mut items:Vec<usize>,selected:usize)->Vec<usize>{
    // Fisher-Yates; playback ordering does not need cryptographic randomness.
    let mut seed=std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).unwrap_or_default().as_nanos() as u64|1;
    for i in (1..items.len()).rev(){seed^=seed<<13;seed^=seed>>7;seed^=seed<<17;items.swap(i,(seed%(i as u64+1)) as usize);}
    if let Some(i)=items.iter().position(|&x|x==selected){items.swap(0,i);}items
}
#[cfg(test)]
mod tests{
    use super::*;use relay_core::Track;
    #[test]fn restores_paths_after_reorder(){let mut s=Session::default();s.queue=vec!["a".into(),"b".into()];s.current=Some("b".into());
        let lib=Library{tracks:vec![Track::new("b".into(),"b".into(),"B".into(),"".into()),Track::new("a".into(),"a".into(),"A".into(),"".into())],warnings:vec![]};
        let q=s.restore_queue(&lib);assert_eq!(q.items(),&[1,0]);assert_eq!(q.current(),Some(0));}
    #[test]fn shuffle_preserves_permutation(){let xs=shuffled((0..100).collect(),42);assert_eq!(xs[0],42);let mut sorted=xs;sorted.sort();assert_eq!(sorted,(0..100).collect::<Vec<_>>());}
    #[test]fn default_settings_backward_compatible(){let s:Session=serde_json::from_str("{}").unwrap();assert!(s.adaptive&&s.left&&s.right);assert_eq!(s.volume,0.2);}
}
