package com.relaymusic.player;
/** Converts Android's packed signed FFT or unsigned 8-bit PCM waveform to relative magnitudes. */
final class SpectrumSignal {
    static boolean hasSignal(byte[] fft){if(fft==null)return false;for(int i=2;i<fft.length;i++)if(fft[i]!=0)return true;return false;}
    static byte[] fromWave(byte[] wave){
        if(wave==null||wave.length<8)return null;
        int n=Integer.highestOneBit(Math.min(1024,wave.length));
        double[] real=new double[n],imag=new double[n];double mean=0;
        for(int i=0;i<n;i++)mean+=wave[i]&255;mean/=n;
        double energy=0;
        for(int i=0;i<n;i++){double sample=(wave[i]&255)-mean;energy+=sample*sample;real[i]=sample*(.5-.5*Math.cos(2*Math.PI*i/(n-1)));}
        if(energy/n<.04)return null;
        for(int i=1,j=0;i<n;i++){int bit=n>>1;for(;(j&bit)!=0;bit>>=1)j^=bit;j^=bit;if(i<j){double v=real[i];real[i]=real[j];real[j]=v;}}
        for(int len=2;len<=n;len<<=1){double angle=-2*Math.PI/len;for(int i=0;i<n;i+=len){for(int j=0;j<len/2;j++){double c=Math.cos(angle*j),s=Math.sin(angle*j);int k=i+j,l=k+len/2;double r=real[l]*c-imag[l]*s,im=real[l]*s+imag[l]*c;real[l]=real[k]-r;imag[l]=imag[k]-im;real[k]+=r;imag[k]+=im;}}}
        byte[] out=new byte[n];double scale=4.0/n;
        for(int i=1;i<n/2;i++){out[2*i]=(byte)Math.round(Math.max(-127,Math.min(127,real[i]*scale)));out[2*i+1]=(byte)Math.round(Math.max(-127,Math.min(127,imag[i]*scale)));}
        return hasSignal(out)?out:null;
    }
    static float magnitude(byte[] fft,int bin){return (float)Math.hypot(fft[2*bin],fft[2*bin+1])/127f;}
    // Decode the PCM analyzer's logarithmic magnitude, then emulate Web Audio's
    // default -100..-30 dB display scale (Hann amplitude -> Blackman FFT magnitude).
    private static final float[] DISPLAY=new float[32769],AMPLITUDE=new float[32769];
    static {for(int i=1;i<DISPLAY.length;i++){double amplitude=Math.expm1(Math.min(1,Math.sqrt(i)/127)*Math.log(41))/40;AMPLITUDE[i]=(float)amplitude;double db=20*Math.log10(Math.max(1e-8,amplitude*.21));DISPLAY[i]=(float)Math.max(0,Math.min(1,(db+100)/70));}}
    private static int power(byte[] fft,int bin){int r=fft[2*bin],i=fft[2*bin+1];return r*r+i*i;}
    static float displayMagnitude(byte[] fft,int bin){return bin<1||bin>=fft.length/2?0:DISPLAY[power(fft,bin)];}
    static float displayBand(byte[] fft,int hz,float low,float high){int lo=Math.max(1,(int)Math.ceil(low*fft.length/hz)),hi=Math.min(fft.length/2-1,Math.max(lo,(int)Math.floor(high*fft.length/hz)));float sum=0;for(int i=lo;i<=hi;i++)sum+=displayMagnitude(fft,i);return sum/Math.max(1,hi-lo+1);}
    static float displayBin(byte[] fft,int hz,float bin){double index=bin*fft.length/2048.0;int k=(int)index;float f=(float)(index-k);return displayMagnitude(fft,k)*(1-f)+displayMagnitude(fft,k+1)*f;}
    static float motionPeak(byte[] fft,int hz,float low,float high){
        if(fft==null||hz<=0)return 0;int lo=Math.max(1,(int)Math.ceil(low*fft.length/hz)),hi=Math.min(fft.length/2-1,(int)Math.floor(high*fft.length/hz));float peak=0;
        for(int i=lo;i<=hi;i++)peak=Math.max(peak,AMPLITUDE[power(fft,i)]);return peak;
    }
    // A local peak alone can be a quiet overtone. Require real low-end energy too.
    static float bassDrive(float raw,float relative,float other){
        float g=clamp((raw-.12f)/.22f);
        float focus=.58f+.42f*clamp((raw-.21f*other)/.15f);
        float r=clamp((relative-.16f)/.84f);
        return clamp(g*g*(3-2*g)*focus*(.65f*r*r+.35f*clamp(raw)));
    }
    static float clamp(float v){return Math.max(0,Math.min(1,v));}
    static float haloStrokeScale(float bass){return 1.8f+.55f*clamp(bass);}
    static float haloCoreWidth(float bass){return .0068f*haloStrokeScale(bass);}
    static float haloGlowWidth(float bass,float t){float outer=.235f+.045f*clamp(bass);return outer+(haloCoreWidth(bass)-outer)*t;}
    static float haloGlowOpacity(float bass,int i,int n){double peak=.31+.13*clamp(bass),a=peak*Math.pow((double)i/n,3.4),b=peak*Math.pow((double)(i+1)/n,3.4);return (float)((b-a)/(1-a));}
    static final class SectionRange {
        float lo=-1,hi=-1;
        void reset(){lo=hi=-1;}
        float level(float v,float dt,float floor){v=clamp(v);if(lo<0){lo=hi=v;}else{lo=Math.min(v,lo+(v-lo)*(1-(float)Math.exp(-dt/1.6)));hi=Math.max(v,hi+(v-hi)*(1-(float)Math.exp(-dt/2.4)));}return clamp((v-lo)/Math.max(floor,hi-lo));}
        float spectrum(float v,float dt){float rel=level(v,dt,.12f);return v<.035f?0:clamp(.38f*v+.62f*rel*Math.min(1,v/.18f));}
    }
    static double haloPitchBin(double u,int length){u=Math.max(0,Math.min(1,u));return u<=.36?2*Math.pow(4,u/.36):u<=.72?8*Math.pow(85/8.0,(u-.36)/.36):85*Math.pow(Math.min(430,length-1)/85.0,(u-.72)/.28);}
    static double haloPitchSample(float[] levels,double u){double f=haloPitchBin(u,levels.length),span=Math.max(.30,f*(.055-.030*u)),sum=0,weight=0;for(int j=-2;j<=2;j++){double x=Math.max(1,Math.min(levels.length-1,f+j*span*.5));int k=(int)x;double v=levels[k]*(1-x+k)+levels[Math.min(k+1,levels.length-1)]*(x-k),w=3-Math.abs(j);sum+=v*w;weight+=w;}return sum/weight;}
    static double haloTravel(double u,float phase,float hit){double p=clamp(phase);return clamp(hit)*Math.exp(-Math.pow((u-(.82-.82*p))/.17,2))*(1-.35*p);}
    static float haloCrest(float b,float h,float section){return (float)(clamp((section-.30f)/.65f)*Math.pow(clamp((b-.25f)/.65f),.75)*(.55+.45*clamp(h)));}
    static float haloWidthFactor(float[] levels,double angle,boolean live,float bass,float phase,float hit){if(!live||levels.length<4)return .48f;double u=Math.acos(Math.max(-1,Math.min(1,-Math.sin(angle))))/Math.PI,v=haloPitchSample(levels,u),low=Math.exp(-Math.pow(u/.38,2));return (float)(.26+.48*v+.68*low*clamp(bass)+.28*haloTravel(u,phase,hit));}
    // Match desktop's unclipped physical-level display and fixed 23.4375 Hz reference bins.
    static float haloMagnitude(byte[] fft,int k){if(k<1||k>=fft.length/2)return 0;double db=20*Math.log10(Math.max(1e-8,AMPLITUDE[power(fft,k)]*.21));return clamp((float)((db+85)/73));}
    static float haloBin(byte[] fft,int hz,int bin){double x=bin*48000.0*fft.length/(hz*2048.0);int k=(int)x;float f=(float)(x-k);return haloMagnitude(fft,k)*(1-f)+haloMagnitude(fft,k+1)*f;}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity){return haloRadius(levels,angle,live,bass,intensity,0,0,0);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit){return haloRadius(levels,angle,live,bass,intensity,phase,hit,0);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit,float section){
        return haloRadius(levels,angle,live,bass,intensity,phase,hit,section,haloSharpness(levels));
    }
    static float haloSharpness(float[] levels){if(levels.length<86)return 0;float peak=0,sum=0;int n=0;for(int k=85;k<Math.min(431,levels.length);k++){float v=levels[k];peak=Math.max(peak,v);sum+=v;n++;}return clamp((.72f*peak+.28f*sum/Math.max(1,n)-.16f)/.68f);}
    static double haloFold(double u,float b,float h,float section){double strength=Math.max(Math.max(clamp((section-.15f)/.43f)*clamp((b-.20f)/.40f),.99*clamp((b-.72f)/.18f)),clamp((h-.18f)/.55f)*clamp((b-.16f)/.42f));return strength*Math.pow(Math.max(0,1-Math.pow(u/.44,2)),2);}
    static void haloDominant(float[] source,float[] out){System.arraycopy(source,0,out,0,source.length);float peak=0;for(int i=85;i<Math.min(431,source.length);i++)peak=Math.max(peak,source[i]);float gate=Math.max(16f/255,peak*.43f);for(int i=85;i<source.length;i++){int span=Math.max(3,Math.round(i*.026f));float sum=0,weight=0;for(int j=-span;j<=span;j++){int k=Math.max(85,Math.min(source.length-1,i+j)),w=span+1-Math.abs(j);sum+=source[k]*w;weight+=w;}float v=Math.max(sum/weight,source[i]*.82f),keep=clamp((v-gate)/Math.max(20f/255,peak*.25f));out[i]=v*(.12f+.88f*keep);}}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit,float section,float sharpness){
        if(!live||levels.length<4)return .265f;
        double u=Math.acos(Math.max(-1,Math.min(1,-Math.sin(angle))))/Math.PI,b=clamp(bass),h=clamp(hit),q=clamp(sharpness);
        double v=haloPitchSample(levels,u),top=Math.exp(-Math.pow(u/.32,2));
        double detail=(.295-.095*u)*((.08+.92*Math.min(1,u*u/.1225+Math.max(0,(v-.38)*1.45)))*Math.pow(v,1+.38*u*q)-.22*u),body=Math.pow(b,1.15)*(.014+.105*top*(.35+.65*v)),impact=h*(.024+.075*top)+.092*haloTravel(u,phase,hit),surge=haloCrest(bass,hit,section)*(.012+.043*top);
        double I=Math.max(0,Math.min(2,intensity)),outer=.265+.28*Math.tanh(I*(detail+body)/.42)+.15*Math.tanh(I*(impact+surge)/.18),fold=haloFold(u,bass,hit,section)*Math.min(1,I/1.35),tucked=.245+.10*Math.pow(Math.min(1,u/.44),2);return (float)Math.max(.17,outer+(tucked-outer)*fold);
    }
    static float band(byte[] fft,int sampleRate,float low,float high){
        if(fft==null||fft.length<8||sampleRate<=0)return 0;
        int first=Math.max(1,Math.round(low*fft.length/sampleRate));
        int last=Math.min(fft.length/2-1,Math.max(first,Math.round(high*fft.length/sampleRate)));
        float peak=0;for(int i=first;i<=last;i++)peak=Math.max(peak,magnitude(fft,i));return peak;
    }
}
