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

 static String quip(String seed,String slot,String bank){String[] lines;switch(bank){
 case "intro":lines=new String[]{"The receipts are in. Your headphones have some explaining to do.","The music department has filed its monthly report. It is very loud.","Welcome to your personal soundtrack audit. No spreadsheets required.","Another month, another episode of You vs. the play button.","Your listening history has entered the chat.","A little chaos, a little rhythm, a whole month of you."};break;
 case "intro_repeat":lines=new String[]{"A certain song would like to thank you for your continued service.","Plot twist: the play button had a favorite.","This month had a main character. Spoiler: it was a song.","The repeat button has requested a performance review."};break;
 case "intro_explore":lines=new String[]{"Your queue had more plot twists than a season finale.","Your music library apparently has side quests.","One soundtrack? You said absolutely not.","The shuffle button respects your commitment to variety."};break;
 case "heavy":lines=new String[]{"Your headphones deserve a tiny vacation.","Your soundtrack put in a full shift. Several, actually.","Silence was clearly not the headliner.","The play button is asking for overtime pay."};break;
 case "medium":lines=new String[]{"That is a respectable amount of sonic research.","A solid month of pressing play and meaning it.","The speakers understood the assignment.","A soundtrack with excellent attendance."};break;
 case "light":lines=new String[]{"Small sample, big soundtrack energy.","Quality over quantity. The queue approves.","A little music goes a long way.","The opening credits are looking promising."};break;
 case "anthem_high":lines=new String[]{"At this point, this track should be paying rent.","Other songs were available. You had other plans.","The repeat button knows this one by heart.","A very committed relationship with one audio file."};break;
 case "anthem_low":lines=new String[]{"It won a very competitive election.","Your library held auditions. This one got the lead.","A quiet favorite with a loud result.","The leaderboard has spoken."};break;
 case "lineup":lines=new String[]{"The rest of the squad has entered the chat.","Your personal charts. No industry executives involved.","The supporting cast deserves a round of applause.","Five-star main-character energy, ranked by actual listening time."};break;
 case "On Repeat":lines=new String[]{"The repeat button and you are now coworkers.","Your favorite track basically has a reserved seat.","Commitment looks good on your queue.","You found the sauce and refused to change the recipe."};break;
 case "Sound Explorer":lines=new String[]{"Your queue needs a passport.","You treat the library like an open-world game.","Side quests? All of them.","Your playlist refuses to stay in one lane."};break;
 case "Daily Soundtracker":lines=new String[]{"Music showed up to your routine with perfect paperwork.","Your headphones have a recurring calendar invite.","Consistency: unlocked. Silence: optional.","Your soundtrack has become a recurring character."};break;
 case "Deep Listener":lines=new String[]{"Your headphones have logged serious mileage.","The queue clocked in and stayed a while.","You have made listening into a whole extracurricular.","Music was not just background scenery this month."};break;
 case "Mood Collector":lines=new String[]{"Your soundtrack is a little museum of moods.","A carefully curated dose of whatever hits.","Your queue is a choose-your-own-adventure.","A small personal universe of sound."};break;
 case "combo_repeat_streak":lines=new String[]{"Bonus title: Repeat Button Regular. A favorite and a routine.","Side quest unlocked: consistency with a theme song.","One track, many days. That is dedication."};break;
 case "combo_explore_heavy":lines=new String[]{"Bonus title: Full-Time Side Quest Hunter.","Variety plus volume of listening: a very busy queue.","Your audio passport is running out of pages."};break;
 case "combo_streak":lines=new String[]{"Bonus title: Soundtrack Attendance Champion.","Your music has a remarkably reliable schedule.","The queue appreciates your recurring visits."};break;
 case "combo_other":lines=new String[]{"No two soundtracks are quite the same.","Your queue writes its own plot.","Your music, your rules."};break;
 case "fingerprints":lines=new String[]{"Achievements, not accusations.","The following evidence was collected at the scene of the play button.","Your unofficial music achievement cabinet.","Your listening habits have left fingerprints. Very musical ones."};break;
 case "outro":lines=new String[]{"See you next month. The play button will be here.","Credits roll. The queue absolutely does not.","Same app, new soundtrack. See you at the next drop.","End of episode. Your music is still the main character.","That concludes this month’s extremely important audio business."};break;
 case "up":lines=new String[]{"The sequel had a bigger soundtrack.","Your queue leveled up.","More listening entered the chat."};break;
 case "down":lines=new String[]{"A shorter soundtrack is still a soundtrack.","The queue took the scenic route.","A different pace, same personal radio."};break;
 case "equal":lines=new String[]{"Perfectly balanced. The audio universe approves.","A suspiciously consistent soundtrack.","The numbers are twins."};break;
 case "no_prior":lines=new String[]{"The origin story begins here.","No earlier chapter on record.","The sequel will have something to compare."};break;
 default:throw new IllegalArgumentException("Unknown replay bank");}return lines[Math.floorMod((seed+"|"+slot).hashCode(),lines.length)];}
}
