package com.relaymusic.player;
public final class SpeedPolicyTest {
    public static void main(String[] args){
        float[][] cases={{.5f,0,.5f},{.65f,0,.65f},{.7f,0,.7f},{.95f,0,.95f},{1,0,1},{2,0,1},{.5f,1,1},{.5f,2,.5f},{1.5f,2,1.5f},{.5f,-1,.5f},{.75f,3,.75f}};
        for(float[] c:cases)if(Math.abs(SpeedPolicy.pitch(c[0],(int)c[1])-c[2])>.00001f)throw new AssertionError(java.util.Arrays.toString(c));
        System.out.println("11 speed policy assertions passed");
    }
}
