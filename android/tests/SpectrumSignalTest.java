package com.relaymusic.player;
public final class SpectrumSignalTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static byte[] tone(int bin,int amplitude){byte[] v=new byte[1024];for(int i=0;i<v.length;i++)v[i]=(byte)Math.round(128+amplitude*Math.sin(2*Math.PI*bin*i/v.length));return v;}
    public static void main(String[] args){
        byte[] silent=new byte[1024];java.util.Arrays.fill(silent,(byte)128);
        check(SpectrumSignal.fromWave(silent)==null);check(SpectrumSignal.fromWave(new byte[1024])==null);
        byte[] bass=SpectrumSignal.fromWave(tone(2,25));check(SpectrumSignal.hasSignal(bass));
        check(SpectrumSignal.band(bass,44100,35,180)>.10f);check(SpectrumSignal.band(bass,44100,2500,11000)<.02f);
        byte[] treble=SpectrumSignal.fromWave(tone(100,25));check(SpectrumSignal.band(treble,44100,2500,11000)>.10f);check(SpectrumSignal.band(treble,44100,35,180)<.02f);
        byte[] quiet=SpectrumSignal.fromWave(tone(2,2));check(SpectrumSignal.hasSignal(quiet));
        byte[] dc=new byte[1024];dc[0]=100;dc[1]=100;check(!SpectrumSignal.hasSignal(dc));
        System.out.println("Real waveform FFT, bass/treble separation, silence and quiet-signal tests passed");
    }
}
