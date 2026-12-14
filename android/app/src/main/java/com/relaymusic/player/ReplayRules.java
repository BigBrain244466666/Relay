package com.relaymusic.player;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
/** Calendar-local release gates and deterministic listener personalities. */
final class ReplayRules {
 static boolean unlocked(String key,String now){try{return YearMonth.parse(key).isBefore(YearMonth.parse(now));}catch(Exception e){return false;}}
 static String previousMonth(String key){return YearMonth.parse(key).minusMonths(1).toString();}
 static String releaseDate(String key){return YearMonth.parse(key).plusMonths(1).atDay(1).format(java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy",Locale.getDefault()));}
 static int streak(Collection<String> days){int best=0,n=0;LocalDate previous=null;for(String key:new TreeSet<>(days)){try{LocalDate d=LocalDate.parse(key);n=previous!=null&&previous.plusDays(1).equals(d)?n+1:1;best=Math.max(best,n);previous=d;}catch(Exception ignored){}}return best;}
 static String kind(long total,int unique,double share,int streak){return share>=.55?"On Repeat":unique>=25&&share<.25?"Sound Explorer":streak>=10?"Daily Soundtracker":total>=36000000?"Deep Listener":"Mood Collector";}
}
