package com.relaymusic.player;
public class DownloadStatusTest {
 static void check(boolean ok){if(!ok)throw new AssertionError("Download status regression");}
 public static void main(String[] args){
  check(DownloadStatus.rateLabel("[download] 12.5% of 10MiB at 30.00KiB/s ETA 00:10").equals("0.03 MB/s"));
  check(DownloadStatus.rateLabel("[download] 50% at 30.00MiB/s").equals("31.46 MB/s"));
  check(DownloadStatus.rateLabel("[download] 50% at 30.00MB/s").equals("30.00 MB/s"));
  check(DownloadStatus.rateLabel("[youtube] Downloading webpage").isEmpty());
  check(DownloadStatus.rateLabel(null).isEmpty());
  DownloadStatus d=new DownloadStatus();check(!d.shouldReport(0,-1));check(d.shouldReport(0,1));check(!d.shouldReport(499,2));check(d.shouldReport(500,2));check(d.shouldReport(501,100));
  System.out.println("10 download status assertions passed");
 }
}
