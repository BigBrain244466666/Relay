package com.relaymusic.player;
public class DownloadFormatTest {
 public static void main(String[] args){
  if(!DownloadFormat.select(false).equals(DownloadFormat.ORIGINAL))throw new AssertionError("Original changed");
  String s=DownloadFormat.select(true);if(!s.startsWith("bestaudio[protocol=https][abr<=96]")||!s.endsWith("/"+DownloadFormat.ORIGINAL))throw new AssertionError("Fast format fallback missing");
  DownloadStatus meter=new DownloadStatus();if(!meter.shouldReportPhase(0,-1)||meter.shouldReportPhase(999,-1)||!meter.shouldReportPhase(1000,-1)||meter.shouldReportPhase(2000,25))throw new AssertionError("Phase reporting");
  System.out.println("Download format and phase checks passed");
 }
}
