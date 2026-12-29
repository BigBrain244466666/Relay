package com.relaymusic.player;
public class CaptionTextTest {
    public static void main(String[] args)throws Exception{
        String demo="WEBVTT\n\n00:00.000 --> 00:00.760\nFirst\n\n00:00.760 --> 00:03.000\nFirst\nSecond\n\n01:02:05.420 --> 01:02:08.250\nSecond\n";
        String out=CaptionText.toLrc(demo);
        if(!out.equals("[00:00.00]First\n[00:00.76]Second\n[00:03.00]\n[62:05.42]Second\n[62:08.25]\n"))throw new AssertionError(out);
        String rolling="00:00 --> 00:02\nintro four five!\n\n00:02 --> 00:03\nFour five six\n\n00:03 --> 00:04\nfive six\nSeven\n\n00:06 --> 00:07\nSeven";
        String cleaned=CaptionText.toLrc(rolling);
        if(!cleaned.equals("[00:00.00]intro four five!\n[00:02.00]six\n[00:03.00]Seven\n[00:04.00]\n[00:06.00]Seven\n[00:07.00]\n"))throw new AssertionError(cleaned);
        if(!CaptionText.toLrc("00:00 --> 00:02\nA B C\nA B C\n\n00:01 --> 00:03\nA B").equals("[00:00.00]A B C\n[00:03.00]\n"))throw new AssertionError();
        if(!CaptionText.toLrc("00:00 --> 00:02\nA B C\n\n00:01 --> 00:03\nA B\n\n00:02 --> 00:04\nA B C D").equals("[00:00.00]A B C\n[00:02.00]D\n[00:04.00]\n"))throw new AssertionError();
        System.out.println("Caption rollover, gaps and timestamps passed");
    }
}
