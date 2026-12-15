package com.relaymusic.player;
/** Audio-driven sustained motion with a separate transient impulse. */
final class HeavyBeatMotion {
    float mean,previous,warm,age=10,strength,side=1,x,y,angle,section,phase,hold;
    void reset(){mean=previous=warm=strength=x=y=angle=section=phase=hold=0;age=10;side=1;}
    void step(float raw,float relative,float dt,boolean enabled){step(raw,relative,dt,enabled,0);}
    void step(float raw,float relative,float dt,boolean enabled,float other){
        if(!enabled){reset();return;}
        dt=Math.max(.001f,Math.min(.07f,dt));raw=Math.max(0,raw);age+=dt;
        if(warm==0){mean=previous=raw;}
        float onset=raw-previous;boolean dominant=raw>=Math.max(.18f,other*.80f),strong=dominant&&(raw>=.26f||(raw>=.21f&&relative>=.86f));
        hold=strong?.48f:Math.max(0,hold-dt);float target=hold>0?Math.max(0,Math.min(1,Math.max(.55f,(raw-.12f)/.32f))):0;
        section+=(target-section)*(1-(float)Math.exp(-dt*(target>section?15:target>0?4:12)));if(section<.002f)section=0;
        if(strong&&raw>=.68f&&warm>=.20f&&age>=.20f&&onset>=Math.max(.16f,mean*.38f)){age=0;strength=.55f+.45f*Math.max(0,Math.min(1,(raw-.21f)/.35f));side=-side;}
        warm+=dt;mean+=(raw-mean)*(1-(float)Math.exp(-dt*3));previous=raw;phase=(float)((phase+dt*(4+relative*3))%(Math.PI*2));
        float e=age<.24f&&section>.08f?strength*(float)(Math.exp(-age*18)*Math.cos(age*22)):0;
        x=side*e*.0115f;y=-e*.0042f;angle=side*e*1.5f;
    }
}
