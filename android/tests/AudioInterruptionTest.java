package com.relaymusic.player;
public class AudioInterruptionTest {
    static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){AudioInterruption p=new AudioInterruption();
        eq(p.change(-2,true),1);eq(p.change(-3,false),0);eq(p.change(1,false),2);eq(p.change(1,false),0);
        eq(p.change(-3,true),1);p.cancel();eq(p.change(1,false),0);
        eq(p.change(-2,true),1);eq(p.change(-1,false),3);eq(p.change(1,false),0);
        eq(p.change(-1,true),3);eq(p.change(1,false),0);eq(p.change(-2,false),0);
        System.out.println("12 audio interruption assertions passed");}
}
