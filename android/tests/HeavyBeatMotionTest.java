package com.relaymusic.player;
public class HeavyBeatMotionTest {
  static void check(boolean ok){if(!ok)throw new AssertionError();}
  public static void main(String[] args){HeavyBeatMotion m=new HeavyBeatMotion();for(int i=0;i<30;i++)m.step(.12f,.7f,.033f,true);check(m.angle==0);m.step(.125f,.8f,.033f,true);m.step(.12f,.7f,.033f,true);check(m.angle==0);m.step(.32f,1,.033f,true);m.step(.31f,.96f,.033f,true);check(Math.abs(m.angle)>.5f&&Math.abs(m.angle)<=3.2f);check(Math.abs(m.x)<=.0145f);for(int i=0;i<30;i++)m.step(.31f,.96f,.033f,true);check(m.angle==0);m.step(.5f,1,.033f,false);check(m.angle==0&&m.warm==0);for(int i=0;i<30;i++)m.step(.002f,.8f,.033f,true);m.step(.009f,1,.033f,true);m.step(.009f,1,.033f,true);check(m.angle==0);System.out.println("Android heavy-beat motion assertions passed");}
}
