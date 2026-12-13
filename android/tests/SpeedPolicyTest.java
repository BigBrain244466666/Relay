package com.relaymusic.player;
public final class SpeedPolicyTest {
    public static void main(String[] args){
        float[][] cases={{.5f,0,.5f},{.65f,0,.65f},{.7f,0,1},{1,0,1},{2,0,1},{.5f,1,1},{.5f,2,.5f},{1.5f,2,1.5f},{.5f,-1,.5f},{.75f,3,1}};
        for(float[] c:cases)if(Math.abs(SpeedPolicy.pitch(c[0],(int)c[1])-c[2])>.00001f)throw new AssertionError(java.util.Arrays.toString(c));
        System.out.println("10 speed policy assertions passed");
    }
}
