package com.relaymusic.player;
public class HeavyBeatMotionTest {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){HeavyBeatMotion m=new HeavyBeatMotion();for(int i=0;i<120;i++)m.step(.08f,1,1f/60,true,.5f);check(m.section==0&&m.angle==0);for(int i=0;i<120;i++)m.step(.28f,1,1f/60,true,.8f);check(m.section==0);m.step(.55f,1,1f/60,true,.2f);check(m.angle==0);m.step(.80f,1,1f/60,true,.2f);check(Math.abs(m.angle)>.5);for(int i=0;i<120;i++)m.step(i%20==0?.55f:.04f,i%20==0?1:.1f,1f/60,true,.2f);check(m.section>.4f);for(int i=0;i<120;i++)m.step(.55f,.96f,1f/60,true,.2f);check(m.section>.8f);for(int i=0;i<120;i++)m.step(.05f,1,1f/60,true,.8f);check(m.section==0&&m.angle==0);m.step(.9f,1,1f/60,false);check(m.angle==0&&m.warm==0);double[] samples=new double[2048];for(int i=0;i<samples.length;i++)samples[i]=.5*Math.sin(2*Math.PI*4*i/2048);PcmAnalysis.Frame f=PcmAnalysis.analyze(samples,48000);check(SpectrumSignal.motionPeak(f.fft,48000,35,170)>.45f);check(SpectrumSignal.motionPeak(f.fft,48000,200,9000)<.05f);m.reset();for(int i=0;i<120;i++)m.step(.35f,.95f,1f/60,true,.1f);check(m.x==0&&m.angle==0);m.step(.75f,1,1f/60,true,.1f);check(Math.abs(m.x)>.005f);for(int i=0;i<60;i++)m.step(.75f,1,1f/60,true,.1f);check(m.x==0&&m.angle==0);m.reset();for(int i=0;i<100;i++)m.step(i%2==0?.20f:.04f,1,1f/60,true,.1f);check(m.pulse==0);m.step(.55f,1,1f/60,true,.1f);check(m.pulse>.2f&&m.x==0);for(int i=0;i<6;i++)m.step(i%2==0?.04f:.60f,1,1f/60,true,.1f);check(m.pulseAge>.09f);for(int i=0;i<100;i++)m.step(.04f,1,1f/60,true,.1f);check(m.pulse==0);m.reset();for(int i=0;i<60;i++)m.step(.12f,.2f,1f/60,true,.75f);m.step(.31f,.9f,1f/60,true,.75f);check(m.pulse>.2f&&m.phase==0&&m.x==0);for(int i=0;i<12;i++)m.step(.12f,.2f,1f/60,true,.75f);check(m.phase>.4f&&m.phase<.7f);m.reset();
 for(int i=0;i<60;i++)m.step(.10f,.1f,1f/60,true,.2f);
 int hits=0;
 for(int i=0;i<90;i++){
   m.step(i%9==0?.54f:.10f,1,1f/60,true,.25f);
   if(m.pulseAge==0)hits++;
 }
 check(hits==10);
 System.out.println("Android absolute bass gate, FFT amplitude and mixed-song pulse timing passed");}
}
