package com.relaymusic.player;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
/** Timestamped, bounded PCM history. Audio thread writes, UI reads by media clock. */
final class PcmAnalysis {
    static final int N=2048, CAPACITY=256;
    static final class Frame {
        // No full spectrum is allocated for a library-only frame.
        final float bass;
        Frame(float bass,int hz,long mediaUs){this.fft=null;this.bass=bass;this.hz=hz;this.mediaUs=mediaUs;this.time=System.nanoTime();this.rms=0;}
        final byte[] fft; final int hz; final double rms; final long time,mediaUs;
        Frame(byte[] fft,int hz,double rms){this(fft,hz,rms,-1);}
        Frame(byte[] fft,int hz,double rms,long mediaUs){this.bass=0;this.fft=fft;this.hz=hz;this.rms=rms;this.mediaUs=mediaUs;this.time=System.nanoTime();}
    }
    private final double[] samples=new double[N];
    private final Plan plan=new Plan(N);
    private final Frame[] history=new Frame[CAPACITY];
    private int count,channels=2,hz=44100,skip,head,size;
    private long total,anchor=-1,presentation=-1;
    private boolean enabled; private volatile int mode=2; // 0 idle, 1 bass, 2 full spectrum
    private volatile Frame latest;
    void presentation(long us){presentation=us;}
    void discontinuity(){count=skip=0;total=0;anchor=presentation=-1;clear();}
    void configure(int rate,int channelCount,boolean pcm16){hz=rate;channels=channelCount;enabled=pcm16&&rate>0&&channels>0;count=skip=0;total=0;anchor=-1;clear();}
    private synchronized void clear(){java.util.Arrays.fill(history,null);head=size=0;latest=null;}
    void requested(boolean on){mode=on?2:0;}
    void requestBass(){mode=1;}
    Frame latest(){Frame f=latest;return f!=null&&System.nanoTime()-f.time<1_500_000_000L?f:null;}
    private synchronized void publish(Frame f){history[head]=f;head=(head+1)%CAPACITY;if(size<CAPACITY)size++;latest=f;}
    synchronized Frame at(long mediaUs){
        // Never display decoded future audio. Center timestamps describe the FFT window.
        for(int i=1;i<=size;i++){Frame f=history[(head-i+CAPACITY)%CAPACITY];if(f.mediaUs<0)continue;if(f.mediaUs<=mediaUs)return mediaUs-f.mediaUs<=180_000?f:null;}
        return null;
    }
    void accept(ByteBuffer input){
        if(!enabled)return;
        if(anchor<0&&presentation>=0)anchor=presentation-total*1_000_000L/hz;
        int frames=input.remaining()/(channels*2);
        if(mode==0){total+=frames;count=skip=0;if(latest!=null)clear();return;}
        // Absolute reads keep the playback buffer position and byte order untouched.
        ByteBuffer b=input.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        while(b.remaining()>=channels*2){
            int strongest=0;for(int i=0;i<channels;i++){int s=b.getShort();if(Math.abs(s)>Math.abs(strongest))strongest=s;}
            total++;if(skip>0){skip--;continue;}
            samples[count++]=strongest/32768.0;
            if(count==N){long center=anchor<0?-1:anchor+(total-N/2L)*1_000_000L/hz;publish(mode==1?plan.lowEnd(samples,hz,center):plan.analyze(samples,hz,center));// Half-overlap at 44.1/48 kHz catches transients at Hann window edges.
                int hop=Math.max(N/2,hz/50);
                count=Math.max(0,N-hop);
                if(count>0)System.arraycopy(samples,hop,samples,0,count);
                skip=Math.max(0,hop-N);}
        }
    }
    static Frame analyze(double[] input,int hz){return new Plan(input.length).analyze(input,hz,-1);}
    /** Precomputed window, bit-reversal and twiddles; reusable work arrays. */
    private static final class Plan {
        final int n;final double[] real,imag,window,cos,sin;final int[] reverse;
        Plan(int n){if(n<2||Integer.bitCount(n)!=1)throw new IllegalArgumentException("FFT length");this.n=n;real=new double[n];imag=new double[n];window=new double[n];cos=new double[n/2];sin=new double[n/2];reverse=new int[n];int bits=Integer.numberOfTrailingZeros(n);for(int i=0;i<n;i++){window[i]=.5-.5*Math.cos(2*Math.PI*i/(n-1));reverse[i]=Integer.reverse(i) >>> (32-bits);}for(int i=0;i<n/2;i++){cos[i]=Math.cos(-2*Math.PI*i/n);sin[i]=Math.sin(-2*Math.PI*i/n);}}
        // Goertzel evaluates only the FFT bins in 36–130 Hz (four at 48 kHz).
        // Keep the same Hann window and frame centres as the full visualizer.
        Frame lowEnd(double[] input,int hz,long mediaUs){
            double mean=0,peak=0;
            for(double x:input)mean+=x;
            mean/=n;
            for(int i=0;i<n;i++)real[i]=(input[i]-mean)*window[i];
            int lo=Math.max(1,(int)Math.ceil(36.0*n/hz)),hi=Math.min(n/2-1,130*n/hz);
            for(int k=lo;k<=hi;k++){
                double c=2*cos[k],u=0,v=0;
                for(int i=0;i<n;i++){
                    double next=real[i]+c*u-v;v=u;u=next;
                }
                peak=Math.max(peak,u*u+v*v-c*u*v);
            }
            return new Frame((float)Math.min(1,Math.sqrt(peak)*4/n),hz,mediaUs);
        }
        Frame analyze(double[] input,int hz,long mediaUs){double mean=0,sum=0;for(double x:input){mean+=x;sum+=x*x;}mean/=n;double rms=Math.sqrt(sum/n);
            for(int i=0;i<n;i++){real[reverse[i]]=(input[i]-mean)*window[i];imag[i]=0;}
            for(int len=2;len<=n;len<<=1){int stride=n/len;for(int i=0;i<n;i+=len)for(int j=0;j<len/2;j++){int t=j*stride,k=i+j,l=k+len/2;double r=real[l]*cos[t]-imag[l]*sin[t],m=real[l]*sin[t]+imag[l]*cos[t];real[l]=real[k]-r;imag[l]=imag[k]-m;real[k]+=r;imag[k]+=m;}}
            byte[] fft=new byte[n];for(int i=1;i<n/2;i++){double re=real[i]*4/n,im=imag[i]*4/n;double mag=Math.hypot(re,im);if(mag<.000025)continue;double mapped=Math.min(127,127*Math.log1p(40*mag)/Math.log(41));fft[2*i]=(byte)Math.round(mapped*re/mag);fft[2*i+1]=(byte)Math.round(mapped*im/mag);}return new Frame(fft,hz,rms,mediaUs);
        }
    }
}
