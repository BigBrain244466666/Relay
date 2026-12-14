package com.relaymusic.player;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
/** Small, bounded PCM analyzer. No microphone or second decoder. */
final class PcmAnalysis {
    static final int N=2048;
    static final class Frame {
        final byte[] fft; final int hz; final double rms; final long time;
        Frame(byte[] fft,int hz,double rms){this.fft=fft;this.hz=hz;this.rms=rms;this.time=System.nanoTime();}
    }
    private final double[] samples=new double[N];
    private int count,channels=2,hz=44100,skip;
    private boolean enabled;
    private volatile Frame latest;
    void configure(int rate,int channelCount,boolean pcm16){hz=rate;channels=channelCount;enabled=pcm16&&rate>0&&channels>0;count=skip=0;latest=null;}
    Frame latest(){Frame f=latest;return f!=null&&System.nanoTime()-f.time<1_500_000_000L?f:null;}
    void accept(ByteBuffer input){
        if(!enabled)return;
        ByteBuffer b=input.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        while(b.remaining()>=channels*2){
            int strongest=0;for(int i=0;i<channels;i++){int s=b.getShort();if(Math.abs(s)>Math.abs(strongest))strongest=s;}
            if(skip>0){skip--;continue;}
            samples[count++]=strongest/32768.0;
            if(count==N){latest=analyze(samples,hz);count=0;skip=Math.max(0,hz/30-N);}
        }
    }
    static Frame analyze(double[] input,int hz){
        int n=input.length;double[] real=new double[n],imag=new double[n];double mean=0,sum=0;
        for(double x:input){mean+=x;sum+=x*x;}mean/=n;double rms=Math.sqrt(sum/n);
        for(int i=0;i<n;i++)real[i]=(input[i]-mean)*(.5-.5*Math.cos(2*Math.PI*i/(n-1)));
        for(int i=1,j=0;i<n;i++){int bit=n>>1;for(;(j&bit)!=0;bit>>=1)j^=bit;j^=bit;if(i<j){double t=real[i];real[i]=real[j];real[j]=t;}}
        for(int len=2;len<=n;len<<=1){double a=-2*Math.PI/len;for(int i=0;i<n;i+=len)for(int j=0;j<len/2;j++){double c=Math.cos(a*j),s=Math.sin(a*j);int k=i+j,l=k+len/2;double r=real[l]*c-imag[l]*s,m=real[l]*s+imag[l]*c;real[l]=real[k]-r;imag[l]=imag[k]-m;real[k]+=r;imag[k]+=m;}}
        // Preserve actual amplitude; a gentle logarithmic mapping retains quiet frequency detail.
        byte[] fft=new byte[n];for(int i=1;i<n/2;i++){double re=real[i]*4/n,im=imag[i]*4/n;double mag=Math.hypot(re,im);if(mag<.000025)continue;double mapped=Math.min(127,127*Math.log1p(40*mag)/Math.log(41));fft[2*i]=(byte)Math.round(mapped*re/mag);fft[2*i+1]=(byte)Math.round(mapped*im/mag);}
        return new Frame(fft,hz,rms);
    }
}
