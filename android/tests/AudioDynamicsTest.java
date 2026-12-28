package com.relaymusic.player;
public class AudioDynamicsTest {
 public static void main(String[] args){
  AudioDynamics.Motion spin=new AudioDynamics.Motion(16000),reverse=new AudioDynamics.Motion(16000);
  spin.frame((short)12345,(short)-30000,0,.8f,.2f);
  if(spin.l!=12345||spin.r!=-30000)throw new AssertionError("8D dry bypass");
  boolean left=false,right=false;
  for(int i=0;i<80000;i++){
   spin.frame((short)16000,(short)16000,1,1,.25f);
   reverse.frame((short)16000,(short)16000,1,1,-.25f);
   if(Math.abs(spin.l-reverse.r)>2||Math.abs(spin.r-reverse.l)>2)throw new AssertionError("direction");
   if(spin.l>spin.r+9000)left=true;
   if(spin.r>spin.l+9000)right=true;
  }
  if(!left||!right)throw new AssertionError("stereo sweep");
  for(int i=0;i<5000;i++)spin.frame((short)9000,(short)-8000,0,1,.25f);
  if(spin.l!=9000||spin.r!=-8000)throw new AssertionError("restore dry");
  System.out.println("Stereo movement, reversal and dry return passed");
  AudioDynamics.Meter quiet=new AudioDynamics.Meter(100),loud=new AudioDynamics.Meter(100),silent=new AudioDynamics.Meter(100);for(int i=0;i<1000;i++){quiet.add(.07f);loud.add(.28f);silent.add(0);}if(Math.abs(quiet.gain()-2)>.01||Math.abs(loud.gain()-.5)>.01||silent.gain()!=1)throw new AssertionError("level match");AudioDynamics.Echo e=new AudioDynamics.Echo(8000,1);for(int i=0;i<1000;i++)if(e.process((short)1234,0,1)!=1234)throw new AssertionError("bypass");e=new AudioDynamics.Echo(8000,1);for(int i=0;i<8000;i++)e.process((short)0,1,1);e.process((short)20000,1,1);int peak=0;for(int i=1;i<4200;i++){int y=e.process((short)0,1,1);if(i<608&&y!=0)throw new AssertionError("noise before echo");peak=Math.max(peak,Math.abs(y));if(i>4000&&Math.abs(y)>1)throw new AssertionError("tail");}if(peak<100)throw new AssertionError("missing echo");System.out.println("Fixed gain, exact bypass and filtered echo tests passed");}
}
