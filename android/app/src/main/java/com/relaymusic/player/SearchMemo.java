package com.relaymusic.player;
import java.util.LinkedHashMap;
final class SearchMemo {
 private static final long TTL=120000;private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>(16,.75f,true);
 private static class Entry{String value;long until;Entry(String v,long u){value=v;until=u;}}
 synchronized String get(String key,long now){Entry e=entries.get(key);if(e==null)return null;if(now>=e.until){entries.remove(key);return null;}return e.value;}
 synchronized void put(String key,String value,long now){if(value==null||value.length()>256000)return;entries.put(key,new Entry(value,now+TTL));while(entries.size()>12)entries.remove(entries.keySet().iterator().next());}
}
