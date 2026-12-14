package com.relaymusic.player;
import java.util.*;
public class ReplayRulesTest {
 public static void main(String[] args){
 if(ReplayRules.unlocked("2026-12","2026-12")||!ReplayRules.unlocked("2026-12","2027-01")||ReplayRules.unlocked("2027-02","2027-01"))throw new AssertionError("release gate");
 if(!ReplayRules.previousMonth("2027-01").equals("2026-12"))throw new AssertionError("year boundary");
 if(ReplayRules.streak(Arrays.asList("2026-12-01","2026-12-02","2026-12-03","2026-12-05"))!=3)throw new AssertionError("streak");
 if(!ReplayRules.kind(100000,1,1,1).equals("On Repeat")||!ReplayRules.kind(100000,30,.1,1).equals("Sound Explorer")||!ReplayRules.kind(100000,10,.2,11).equals("Daily Soundtracker")||!ReplayRules.kind(40000000,10,.2,2).equals("Deep Listener")||!ReplayRules.kind(100000,10,.2,2).equals("Mood Collector"))throw new AssertionError("personality");
 String seed="2026-12|Example|Artist|3600|4|10|7|3";
 if(!ReplayRules.quip(seed,"intro","intro").equals(ReplayRules.quip(seed,"intro","intro")))throw new AssertionError("stable copy");
 Set<String> variations=new HashSet<>();for(int i=0;i<100;i++)variations.add(ReplayRules.quip("2026-12|song"+i,"intro","intro"));if(variations.size()!=6)throw new AssertionError("copy variety");
 System.out.println("ReplayRules: year rollover, gating, streaks, five personalities passed");
 }
}
