package com.relaymusic.player;
/** Fixed per-track level estimate and bounded, filtered multi-tap room echo. */
final class AudioDynamics {
    static final class Meter {
        private double energy,window,peak; private int count,active; private final int block;
        Meter(int samplesPerWindow){block=Math.max(1,samplesPerWindow);}
        void add(float s){if(!Float.isFinite(s))return;peak=Math.max(peak,Math.abs(s));window+=s*s;if(++count==block){finish();}}
        private void finish(){if(count>0&&window/count>0.0001){energy+=window/count;active++;}window=0;count=0;}
        float gain(){finish();if(active==0||peak<=0)return 1;return (float)Math.max(.25,Math.min(2,Math.min(.14/Math.sqrt(energy/active),.94/peak)));}
    }
    static final class Echo {
        private final int[] taps;private final float[] weights={.27f,.18f,.12f,.08f,.05f};private final float[] delay,filter;private final int channels,frames;private final float alpha;private int pos,ch;private float mix;
        Echo(int rate,int channels){this.channels=channels;int[] ms={76,143,219,337,491};taps=new int[ms.length];for(int i=0;i<ms.length;i++)taps[i]=Math.max(1,rate*ms[i]/1000);frames=taps[taps.length-1]+1;delay=new float[frames*channels];filter=new float[channels];alpha=(float)(1-Math.exp(-2*Math.PI*3400/rate));}
        short process(short sample,float wet,float gain){float x=sample/32768f;filter[ch]+=alpha*(x-filter[ch]);delay[pos*channels+ch]=filter[ch];mix+=Math.max(-.001f,Math.min(.001f,wet-mix));float tail=0;for(int i=0;i<taps.length;i++){int offset=(pos-taps[i]+frames)%frames;tail+=weights[i]*delay[offset*channels+ch];}float y=(x*(1-.36f*mix)+tail*.6f*mix)*gain;if((mix>0||gain!=1)&&Math.abs(y)>.90f)y=Math.copySign(.90f+.095f*(float)Math.tanh((Math.abs(y)-.90f)/.095f),y);if(++ch==channels){ch=0;if(++pos==frames)pos=0;}return (short)Math.max(-32768,Math.min(32767,Math.round(y*32768)));}
    }
}
