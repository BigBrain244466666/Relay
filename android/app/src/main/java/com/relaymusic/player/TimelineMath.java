package com.relaymusic.player;
/** Android player positions are milliseconds; slider products must be computed in 64 bits. */
final class TimelineMath {
    static int target(int duration,int progress,int max){
        if(duration<=0||max<=0)return 0;
        return (int)((long)duration*Math.max(0,Math.min(max,progress))/max);
    }
    static int progress(int duration,int position,int max){
        if(duration<=0||max<=0)return 0;
        return (int)((long)Math.max(0,Math.min(duration,position))*max/duration);
    }
    static int offset(int duration,int position,int delta){
        return (int)Math.max(0,Math.min((long)Math.max(0,duration),(long)position+delta));
    }
}
