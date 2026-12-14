package com.relaymusic.player;
public class HeavyBeatMotionTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){HeavyBeatMotion m=new HeavyBeatMotion();for(int i=0;i<60;i++)m.step(.35f,.7f,1f/60,true,.20f);check(m.section==0);m.step(.72f,1,1f/60,true,.20f);check(Math.abs(m.angle)>.5);for(int i=0;i<120;i++)m.step(i%20==0?.8f:.4f,i%20==0?1:.4f,1f/60,true,.20f);check(m.section>.4f);for(int i=0;i<120;i++)m.step(.72f,.96f,1f/60,true,.20f);check(m.section>.8f);for(int i=0;i<240;i++)m.step(.05f,.1f,1f/60,true,.20f);check(m.section==0);m.step(.9f,1,1f/60,false);check(m.angle==0&&m.warm==0);System.out.println("Android sustained motion passed");}
}
