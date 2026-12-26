package com.relaymusic.player;
import java.nio.*;
public class PcmAnalysisTest {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    static ByteBuffer tone(int hz,double f,double amp,boolean rightOnly){ByteBuffer b=ByteBuffer.allocate(PcmAnalysis.N*4).order(ByteOrder.LITTLE_ENDIAN);for(int i=0;i<PcmAnalysis.N;i++){short s=(short)Math.round(32767*amp*Math.sin(2*Math.PI*f*i/hz));b.putShort(rightOnly?(short)0:s);b.putShort(rightOnly?s:(short)-s);}b.flip();return b;}
    public static void main(String[] args){
        for(int hz:new int[]{44100,48000}){
            PcmAnalysis p=new PcmAnalysis();p.configure(hz,2,true);
            ByteBuffer b=tone(hz,94,.55,false);p.accept(b);PcmAnalysis.Frame f=p.latest();
            check(b.position()==0,"tap must not consume playback bytes");check(f!=null&&f.hz==hz,"sample rate");
            check(SpectrumSignal.band(f.fft,hz,35,180)>.3,"real bass detected even with opposite stereo phases");
            check(SpectrumSignal.band(f.fft,hz,2500,11000)<.1,"bass does not appear as treble");
            check(Math.abs(f.rms-.55/Math.sqrt(2))<.04,"RMS");
            p.configure(hz,2,true);check(p.latest()==null,"new track or seek clears stale frame");p.accept(tone(hz,4000,.01,true));f=p.latest();
            check(SpectrumSignal.band(f.fft,hz,2500,11000)>.025,"quiet right-channel treble");check(SpectrumSignal.band(f.fft,hz,35,180)<.04,"treble separation");
            p.configure(hz,2,true);p.accept(ByteBuffer.allocate(PcmAnalysis.N*4));f=p.latest();check(f!=null&&f.rms==0&&!SpectrumSignal.hasSignal(f.fft),"silence is valid PCM, not stalled capture");
            p.configure(hz,2,true);p.requestBass();p.presentation(0);p.accept(b);
            f=p.latest();
            check(f.fft==null&&Math.abs(f.bass-.55)<.05,"library detects bass without full spectrum");
            check(p.at(f.mediaUs-1)==null&&p.at(f.mediaUs)==f,"library follows playback clock");
            p.configure(hz,2,true);p.accept(tone(hz,4000,.7,true));
            check(p.latest().bass<.005,"treble cannot trigger library light");
            p.requested(true);p.accept(b);check(p.latest().fft!=null,"full spectrum resumes");
            p.requested(false);p.accept(b);check(p.latest()==null,"off releases frames");
            p.configure(hz,2,false);p.requested(true);p.accept(b);check(p.latest()==null,"unsupported encoding not misread");
        }
        System.out.println("PCM analysis: "+checks+" assertions passed");
    }
}
