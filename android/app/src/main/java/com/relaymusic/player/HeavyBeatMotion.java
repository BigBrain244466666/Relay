package com.relaymusic.player;
/** Bounded motion for rare strong bass onsets; no autonomous beat animation. */
final class HeavyBeatMotion {
    float mean,previous,warm,age=10,strength,side=1,x,y,angle;
    void reset(){mean=previous=warm=strength=x=y=angle=0;age=10;side=1;}
    void step(float raw,float relative,float dt,boolean enabled){step(raw,relative,dt,enabled,.015f);}
    void step(float raw,float relative,float dt,boolean enabled,float floor){
        if(!enabled){reset();return;}
        dt=Math.max(.001f,Math.min(.07f,dt));raw=Math.max(0,raw);age+=dt;
        if(warm==0){mean=previous=raw;}
        float onset=raw-previous;
        if(warm>=.45f&&age>=.30f&&relative>=.74f&&raw>=floor&&raw>mean*1.10f&&onset>=Math.max(floor*.10f,mean*.055f)){
            age=0;strength=.55f+.45f*Math.max(0,Math.min(1,(relative-.74f)/.26f));side=-side;
        }
        warm+=dt;mean+=(raw-mean)*(1-(float)Math.exp(-dt*3));previous=raw;
        float e=age<.55f?strength*(float)(Math.exp(-age*10)*Math.sin(age*35)):0;
        x=side*e*.0145f;y=-e*.0085f;angle=side*e*3.2f;
    }
}
