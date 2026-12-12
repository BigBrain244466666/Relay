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
    static float band(byte[] fft,int sampleRate,float low,float high){
        if(fft==null||fft.length<8||sampleRate<=0)return 0;
        int first=Math.max(1,Math.round(low*fft.length/sampleRate));
        int last=Math.min(fft.length/2-1,Math.max(first,Math.round(high*fft.length/sampleRate)));
        float peak=0;for(int i=first;i<=last;i++)peak=Math.max(peak,magnitude(fft,i));return peak;
    }
}
