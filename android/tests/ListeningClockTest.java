package com.relaymusic.player;
public class ListeningClockTest {
 static void eq(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
 public static void main(String[] args){ListeningClock c=new ListeningClock();eq(c.sample("a",1000,0,1,true),0);eq(c.sample("a",3000,2000,1,true),2000);eq(c.sample("a",5000,2000,1,true),0);eq(c.sample("a",7000,50000,1,true),0);c.reset();eq(c.sample("a",8000,50000,.5f,true),0);eq(c.sample("a",10000,51000,.5f,true),2000);eq(c.sample("a",12000,51000,.5f,false),0);eq(c.sample("a",14000,52000,.5f,true),0);eq(c.sample("b",16000,2000,1,true),0);eq(c.sample("b",40000,26000,1,true),0);System.out.println("Listening clock: 10 assertions passed");}
}
