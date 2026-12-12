package com.relaymusic.player;
import java.util.Locale;
import java.util.regex.*;
/** Throttles UI updates and displays the provider's actual transfer rate, not extraction latency. */
final class DownloadStatus {
 private long last=-1, lastPhase=-1;
 boolean shouldReportPhase(long now,float percent){if(percent>=0)return false;if(lastPhase>=0&&now-lastPhase<1000)return false;lastPhase=now;return true;}
 boolean shouldReport(long now,float percent){if(percent<0)return false;if(last>=0&&now-last<500&&percent<100)return false;last=now;return true;}
 private static final Pattern RATE=Pattern.compile("\\bat\\s+([0-9]+(?:\\.[0-9]+)?)\\s*([KMGT]?i?B)/s\\b",Pattern.CASE_INSENSITIVE);
 static String rateLabel(String line){if(line==null)return "";Matcher m=RATE.matcher(line);if(!m.find())return "";try{double n=Double.parseDouble(m.group(1));String u=m.group(2).toUpperCase(Locale.ROOT);int power="KMGT".indexOf(u.charAt(0))+1;double bytes=n*Math.pow(u.contains("I")?1024:1000,power);return String.format(Locale.ROOT,"%.2f MB/s",bytes/1e6);}catch(RuntimeException e){return "";}}
}
