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
    static float clamp(float v){return Math.max(0,Math.min(1,v));}
    static float haloStrokeScale(float bass){return 1.8f+.55f*clamp(bass);}
    static float haloCoreWidth(float bass){return .0068f*haloStrokeScale(bass);}
    static float haloGlowWidth(float bass,float t){float outer=.235f+.045f*clamp(bass);return outer+(haloCoreWidth(bass)-outer)*t;}
    static float haloGlowOpacity(float bass,int i,int n){double peak=.31+.13*clamp(bass),a=peak*Math.pow((double)i/n,3.4),b=peak*Math.pow((double)(i+1)/n,3.4);return (float)((b-a)/(1-a));}
    static float haloCrest(float b,float h,float section){return (float)(clamp((section-.45f)/.45f)*Math.pow(clamp((b-.30f)/.46f),.8)*(.40+.60*clamp(h)));}
    static float haloWidthFactor(float[] levels,double angle,boolean live,float bass,float phase,float hit){if(!live||levels.length<4)return .48f;double u=Math.acos(Math.max(-1,Math.min(1,-Math.sin(angle))))/Math.PI,f=2+Math.pow((1+Math.sin(angle))/2,2.5)*Math.min(230,levels.length-3);int k=(int)f;double env=levels[k]*(1-f+k)+levels[Math.min(k+1,levels.length-1)]*(f-k),lobe=Math.pow((1+Math.cos(u*5*Math.PI-phase*4.5))/2,2.1),fine=(1+Math.cos(u*19*Math.PI+phase*1.8))/2;return (float)(.28+.26*env+.65*lobe*(.28+.72*clamp(bass))+.19*fine+.24*clamp(hit)*lobe);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity){return haloRadius(levels,angle,live,bass,intensity,0,0,0);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit){return haloRadius(levels,angle,live,bass,intensity,phase,hit,0);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit,float section){
        return haloRadius(levels,angle,live,bass,intensity,phase,hit,section,haloSharpness(levels));
    }
    static float haloSharpness(float[] levels){if(levels.length<86)return 0;float peak=0,sum=0;int n=0;for(int k=85;k<Math.min(431,levels.length);k++){float v=levels[k];peak=Math.max(peak,v);sum+=v;n++;}return clamp((.72f*peak+.28f*sum/Math.max(1,n)-.16f)/.68f);}
    static float haloRadius(float[] levels,double angle,boolean live,float bass,float intensity,float phase,float hit,float section,float sharpness){
        if(!live||levels.length<4)return .265f;
        double u=Math.acos(Math.max(-1,Math.min(1,-Math.sin(angle))))/Math.PI,b=clamp(bass),h=clamp(hit),q=clamp(sharpness);
        double top=Math.exp(-Math.pow((u-.19)/.17,2)),lower=1-.72*u*u;
        double swell=.5+.5*Math.cos(u*2*Math.PI-phase*.8),wave=.5+.5*Math.cos(u*8*Math.PI-phase*1.1),fine=.5+.5*Math.cos(u*24*Math.PI-phase*1.4);
        double detail=(.009+.018*wave)*haloSample(levels,u)+.070*q*Math.pow(fine,1+5*q)*haloSample(levels,.45+.55*u);
        double body=Math.pow(b,1.6)*(.022+.028*swell+.045*top),impact=h*(.027+.070*top+.018*wave*lower);
        double energy=Math.max(0,Math.min(2,intensity))*(detail+body+impact),curve=Math.tanh(energy/.20);
        return (float)(.265+.174*curve+.058*haloCrest(bass,hit,section)*top*(1-.38*curve));
    }
    private static double haloSample(float[] levels,double u){double f=2+Math.pow(Math.max(0,Math.min(1,u)),2.15)*Math.min(430,levels.length-3);int k=(int)f;return Math.pow(Math.max(0,levels[k]*(1-(f-k))+levels[k+1]*(f-k)),.85);}
    static float band(byte[] fft,int sampleRate,float low,float high){
        if(fft==null||fft.length<8||sampleRate<=0)return 0;
        int first=Math.max(1,Math.round(low*fft.length/sampleRate));
        int last=Math.min(fft.length/2-1,Math.max(first,Math.round(high*fft.length/sampleRate)));
        float peak=0;for(int i=first;i<=last;i++)peak=Math.max(peak,magnitude(fft,i));return peak;
    }
}
