package com.relaymusic.player;
/** Audio-driven sustained motion with a separate transient impulse. */
final class HeavyBeatMotion {
    float mean,previous,warm,age=10,strength,side=1,x,y,angle,section,phase,hold,pulse,attackPeak,pulseAge=10,flux=0,waveStrength=0;
    void reset(){mean=previous=warm=strength=x=y=angle=section=phase=hold=pulse=attackPeak=flux=waveStrength=0;age=pulseAge=10;side=1;}
    void step(float raw,float relative,float dt,boolean enabled){step(raw,relative,dt,enabled,0);}
    void step(float raw,float relative,float dt,boolean enabled,float other){
        if(!enabled){reset();return;}
        dt=Math.max(.001f,Math.min(.07f,dt));raw=Math.max(0,raw);age+=dt;pulseAge+=dt;
        if(warm==0){mean=previous=raw;}
        float onset=raw-previous;flux=Math.max(Math.max(0,onset),flux*(float)Math.exp(-dt*18));boolean dominant=raw>=Math.max(.18f,other*.80f),strong=dominant&&(raw>=.26f||(raw>=.21f&&relative>=.86f));
        hold=(strong||raw>=.36f)?.48f:Math.max(0,hold-dt);float target=hold>0?Math.max(0,Math.min(1,Math.max(.55f,(raw-.12f)/.32f))):0;
        section+=(target-section)*(1-(float)Math.exp(-dt*(target>section?15:target>0?4:12)));if(section<.002f)section=0;
        boolean accent=raw>=.24f&&(raw>=.34f||relative>=.72f)&&raw>=mean*1.075f&&flux>=Math.max(.035f,mean*.11f);
        // Match the desktop gate, including the 45 ms attack hold.
        if(raw<attackPeak*.82f)attackPeak=0;
        boolean fresh=attackPeak==0||raw>=attackPeak*1.24f;
        if(warm>=.10f&&pulseAge>=.115f&&accent&&fresh&&onset>.006f){pulseAge=0;waveStrength=.65f+.35f*SpectrumSignal.clamp((raw-.24f)/.36f);attackPeak=raw;flux=0;}
        if(attackPeak>0)attackPeak=Math.max(raw,attackPeak);
        pulse=waveStrength*(float)Math.exp(-Math.max(0,pulseAge-.045f)*19);if(pulse<.002f)pulse=0;
        if(strong&&raw>=.68f&&warm>=.20f&&age>=.36f&&onset>=Math.max(.16f,mean*.38f)){age=0;strength=.55f+.45f*Math.max(0,Math.min(1,(raw-.21f)/.35f));side=-side;}
        warm+=dt;mean+=(raw-mean)*(1-(float)Math.exp(-dt*3));previous=raw;phase=Math.min(1,pulseAge/.38f);
        float e=age<.24f&&section>.08f?strength*(float)(Math.exp(-age*16)):0;
        x=side*e*.0205f;y=-e*.0085f;angle=side*e*2.5f;
    }
}
