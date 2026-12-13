package com.relaymusic.player;
/** Conservative wall-time estimate from monotonic clock and actual media progress. */
final class ListeningClock {
    private String id=""; private long wall=-1, position; private float rate=1; private boolean active;
    long sample(String nextId,long now,long pos,float speed,boolean running){
        long dt=now-wall, dp=pos-position, result=0;
        if(wall>=0&&id.equals(nextId)&&active&&running&&dt>0&&dt<=15000&&dp>0&&dp<=dt*Math.max(rate,speed)*1.5+350)
            result=Math.min(dt,(long)(dp/Math.max(.1f,rate)));
        id=nextId;wall=now;position=pos;rate=speed;active=running;return result;
    }
    void reset(){wall=-1;active=false;}
}
