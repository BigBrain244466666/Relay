package com.relaymusic.player;

import java.io.*;
import java.nio.*;

/** Rate conversion and sample-aligned, gain-matched export. */
final class StemAudio {
    interface Output { void put(float left,float right)throws Exception; }
    static final class Resampler {
        static final int HALF=32,PHASES=512;
        final int rate;
        final Output out;
        final float[][] kernel;
        final float[] left=new float[128],right=new float[128];
        long received,position;
        Resampler(int rate,Output out)throws IOException{
            if(rate<8000||rate>192000)throw new IOException("Unsupported sample rate.");
            this.rate=rate;this.out=out;
            if(rate==44100){kernel=null;return;}
            kernel=new float[PHASES+1][HALF*2];
            double fc=Math.min(1,44100.0/rate)*.965;
            for(int i=0;i<=PHASES;i++){
                double sum=0;float[] k=kernel[i];
                for(int j=0;j<k.length;j++){
                    double x=j-HALF+1-i/(double)PHASES;
                    double a=Math.PI*x/HALF;
                    double win=.42+.5*Math.cos(a)+.08*Math.cos(2*a);
                    double coeff=win*(x==0?fc:Math.sin(Math.PI*x*fc)/(Math.PI*x));
                    k[j]=(float)coeff;sum+=coeff;
                }
                for(int j=0;j<k.length;j++)k[j]/=sum;
            }
        }
        void push(float l,float r)throws Exception{
            if(kernel==null){out.put(l,r);return;}
            int at=(int)(received++&127);left[at]=l;right[at]=r;
            while(position/44100+HALF<received)emit();
        }
        void emit()throws Exception{
            long base=position/44100-HALF+1;
            float[] taps=kernel[(int)((position%44100*PHASES+22050)/44100)];
            float l=0,r=0;
            for(int j=0;j<taps.length;j++){
                int at=(int)(Math.min(received-1,Math.max(0,base+j))&127);
                l+=left[at]*taps[j];r+=right[at]*taps[j];
            }
            out.put(l,r);position+=rate;
        }
        void finish()throws Exception{while(kernel!=null&&position<received*44100)emit();}
    }
    static final class Pair implements StemEngine.Sink,AutoCloseable {
        final File file;
        final OutputStream scratch;
        final ByteBuffer floats=ByteBuffer.allocate(65536).order(ByteOrder.LITTLE_ENDIAN);
        long frames;
        float peak=0;
        Pair(File temp)throws IOException{file=temp;scratch=new FileOutputStream(temp);}
        public void sample(float vl,float vr,float il,float ir)throws IOException{
            float max=Math.max(Math.max(Math.abs(vl),Math.abs(vr)),Math.max(Math.abs(il),Math.abs(ir)));
            if(!Float.isFinite(max))throw new IOException("Invalid model output.");
            peak=Math.max(peak,max);
            floats.putFloat(vl).putFloat(vr).putFloat(il).putFloat(ir);
            frames++;
            if(!floats.hasRemaining()){
                scratch.write(floats.array());floats.clear();
                if((frames%524288)==0&&file.getUsableSpace()<33554432)throw new IOException("Low phone storage. Free space and try again.");
            }
        }
        public void close()throws IOException{try{scratch.write(floats.array(),0,floats.position());}finally{scratch.close();}}
        void export(OutputStream a,OutputStream b,boolean high,StemEngine.Check check)throws IOException{
            int bytes=high?3:2;
            if(frames<=0||file.length()!=frames*16||frames*2*bytes>0xfffffff0L-44)
                throw new IOException("Recording is too long for a WAV pair or the temporary file is incomplete.");
            byte[] header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0x46464952).putInt((int)(36+frames*2*bytes)).putInt(0x45564157)
                .putInt(0x20746d66).putInt(16).putShort((short)1).putShort((short)2)
                .putInt(44100).putInt(44100*2*bytes).putShort((short)(2*bytes)).putShort((short)(8*bytes))
                .putInt(0x61746164).putInt((int)(frames*2*bytes)).array();
            a.write(header);b.write(header);
            float scale=(high?8388607:32767)*Math.min(1f,.985f/Math.max(.000001f,peak));
            byte[] voice=new byte[4096*2*bytes],music=new byte[voice.length];
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
                for(long pos=0;pos<frames;pos+=4096){
                    check.check();int n=(int)Math.min(frames-pos,4096);
                    in.readFully(floats.array(),0,n*16);floats.clear();
                    for(int i=0;i<n;i++)for(int k=0;k<4;k++){
                        int value=Math.round(floats.getFloat()*scale);
                        int index=(2*i+(k&1))*bytes;byte[] dest=k<2?voice:music;
                        dest[index]=(byte)value;dest[index+1]=(byte)(value>>8);
                        if(high)dest[index+2]=(byte)(value>>16);
                    }
                    a.write(voice,0,n*2*bytes);b.write(music,0,n*2*bytes);
                }
            }
        }
    }
}
