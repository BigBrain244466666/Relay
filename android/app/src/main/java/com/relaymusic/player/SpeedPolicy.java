package com.relaymusic.player;
/** Auto uses continuous rate conversion at all speeds below 1×, avoiding time-stretch splices. */
final class SpeedPolicy {
    static int mode(int value){return value>=0&&value<=2?value:0;}
    static float pitch(float speed,int mode){return mode(mode)==2||(mode(mode)==0&&speed<1f)?speed:1f;}
    static String label(int mode){return new String[]{"Auto","Original pitch","Smooth"}[mode(mode)];}
}
