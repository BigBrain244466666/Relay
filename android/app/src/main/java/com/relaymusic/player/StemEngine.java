package com.relaymusic.player;

import ai.onnxruntime.*;
import java.io.*;
import java.nio.*;
import java.util.*;

/** Batch-one stereo MDX. Working memory is independent of song length. */
final class StemEngine implements AutoCloseable {
    static final int RATE=44100, FFT=5120, BINS=FFT/2, HOP=1024, FRAMES=128;
    static final int SIZE=(FRAMES-1)*HOP;
    private final int PAD,OVER,STEP;
    private static final int PLANE=BINS*FRAMES;
    interface Sink { void sample(float vl,float vr,float il,float ir)throws IOException; }
    interface Check {void check()throws IOException;}
    final Check check;
    private final Sink sink;
    private final boolean enhance;
    private final float[][] mix=new float[2][SIZE],pred=new float[2][SIZE],tail;
    private final float[] norm=new float[SIZE],window=new float[FFT],real=new float[FFT],imag=new float[FFT];
    private final FFT5120 fft=new FFT5120();
    private final FloatBuffer input=buffer(),output=buffer();
    private final OrtSession session;
    private int used;
    long written;
    private static FloatBuffer buffer(){
        return ByteBuffer.allocateDirect(4*PLANE*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }
    StemEngine(File model,boolean enhance,Sink sink,Check check)throws Exception{
        this(model,enhance,sink,check,false);
    }
    StemEngine(File model,boolean enhance,Sink sink,Check check,boolean fast)throws Exception{
        PAD=fast?6144:12288;OVER=fast?6144:16384;STEP=SIZE-2*PAD-OVER;
        used=PAD;tail=new float[2][OVER];
        this.enhance=enhance;this.sink=sink;this.check=check;
        for(int j=0;j<FFT;j++)window[j]=(float)(.5-.5*Math.cos(2*Math.PI*j/FFT));
        for(int i=0;i<FRAMES;i++)for(int j=0;j<FFT;j++){
            int k=i*HOP-BINS+j;if(k>=0&&k<SIZE)norm[k]+=window[j]*window[j];
        }
        try(OrtSession.SessionOptions o=new OrtSession.SessionOptions()){
            o.setIntraOpNumThreads(2);o.setInterOpNumThreads(1);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            o.setMemoryPatternOptimization(false);o.setCPUArenaAllocator(false);
            session=OrtEnvironment.getEnvironment().createSession(model.getAbsolutePath(),o);
        }
    }
    public void close()throws OrtException{session.close();}
    void push(float l,float r)throws Exception{
        mix[0][used]=l;mix[1][used++]=r;
        if(used==SIZE){
            process(false);
            for(float[] channel:mix)System.arraycopy(channel,STEP,channel,0,SIZE-STEP);
            used=SIZE-STEP;
        }
    }
    void finish()throws Exception{
        if(used==PAD)throw new IOException("No decoded audio.");
        for(float[] channel:mix)Arrays.fill(channel,used,SIZE,0f);
        process(true);
    }
    private void process(boolean last)throws Exception{
        check.check();
        for(int ch=0;ch<2;ch++){
            Arrays.fill(pred[ch],0);
            for(int i=0;i<FRAMES;i++){
                int start=i*HOP-BINS;
                for(int j=0;j<FFT;j++){
                    int k=start+j;
                    k=k<0?-k:k>=SIZE?2*SIZE-k-2:k;
                    real[j]=mix[ch][k]*window[j];imag[j]=0;
                }
                fft.transform(real,imag,false);
                for(int k=0,pos=ch*2*PLANE+i;k<BINS;k++,pos+=FRAMES){
                    input.put(pos,k<3?0:real[k]);input.put(pos+PLANE,k<3?0:imag[k]);
                }
            }
        }
        infer();synthesize(enhance?.5f:1f);
        if(enhance){
            for(int i=0;i<input.capacity();i++)input.put(i,-input.get(i));
            infer();synthesize(-.5f);
        }
        int count=last?used-PAD:STEP;
        for(int i=0;i<count;i++){
            if((i&8191)==0)check.check();
            int k=i+PAD;
            float left=pred[0][k],right=pred[1][k];
            if(written>0&&i<OVER){
                float w=(float)(.5-.5*Math.cos(Math.PI*i/OVER));
                left=tail[0][i]*(1-w)+left*w;right=tail[1][i]*(1-w)+right*w;
            }
            sink.sample(mix[0][k]-left,mix[1][k]-right,left,right);
        }
        written+=count;
        if(!last)for(int ch=0;ch<2;ch++)System.arraycopy(pred[ch],PAD+STEP,tail[ch],0,OVER);
    }
    private void infer()throws Exception{
        check.check();
        long[] shape={1,4,BINS,FRAMES};OrtEnvironment env=OrtEnvironment.getEnvironment();
        try(OnnxTensor in=OnnxTensor.createTensor(env,input,shape);
            OnnxTensor out=OnnxTensor.createTensor(env,output,shape);
            OrtSession.Result result=session.run(Collections.singletonMap(session.getInputNames().iterator().next(),in),
                Collections.singletonMap(session.getOutputNames().iterator().next(),out))){
            if(result.size()!=1)throw new IOException("Unexpected separator output.");
        }
        check.check();
    }
    private void synthesize(float gain)throws IOException{
        for(int ch=0;ch<2;ch++){
            check.check();
            for(int i=0;i<FRAMES;i++){
                for(int k=0,pos=ch*2*PLANE+i;k<BINS;k++,pos+=FRAMES){
                    real[k]=output.get(pos);imag[k]=k==0?0:output.get(pos+PLANE);
                    if(k>0){real[FFT-k]=real[k];imag[FFT-k]=-imag[k];}
                }
                real[BINS]=imag[BINS]=0;
                fft.transform(real,imag,true);
                int start=i*HOP-BINS;
                for(int j=Math.max(0,-start);j<Math.min(FFT,SIZE-start);j++){
                    int k=start+j;
                    pred[ch][k]+=real[j]*window[j]*(gain*1.019f)/norm[k];
                }
            }
        }
    }
    // Factor 5120 into five radix-2 transforms, then merge their interleaved frequencies.
    static final class FFT5120 {
        private final float[] x=new float[FFT],y=new float[FFT],cos=new float[FFT],sin=new float[FFT];
        private final int[] index=new int[HOP];
        FFT5120(){
            for(int k=0;k<FFT;k++){cos[k]=(float)Math.cos(2*Math.PI*k/FFT);sin[k]=(float)Math.sin(2*Math.PI*k/FFT);}
            for(int k=0;k<HOP;k++)index[k]=5*(Integer.reverse(k)>>>22);
        }
        void transform(float[] re,float[] im,boolean inverse){
            float sign=inverse?1:-1,scale=inverse?1f/FFT:1;
            for(int g=0;g<5;g++){
                int base=g*HOP;
                for(int k=0;k<HOP;k++){x[base+k]=re[index[k]+g];y[base+k]=im[index[k]+g];}
            }
            for(int len=2;len<=HOP;len*=2){
                int half=len/2,step=FFT/len;
                for(int i=0;i<FFT;i+=len)for(int k=0,t=0;k<half;k++,t+=step){
                    int a=i+k,b=a+half;float c=cos[t],s=sin[t]*sign;
                    float u=x[b]*c-y[b]*s,v=x[b]*s+y[b]*c;
                    x[b]=x[a]-u;y[b]=y[a]-v;x[a]+=u;y[a]+=v;
                }
            }
            for(int i=0;i<FFT;i++){
                int b=i%HOP;float r=x[b],q=y[b];
                for(int g=1,t=i;g<5;g++){
                    b+=HOP;float c=cos[t],s=sin[t]*sign;
                    r+=x[b]*c-y[b]*s;q+=x[b]*s+y[b]*c;
                    t+=i;if(t>=FFT)t-=FFT;
                }
                re[i]=r*scale;im[i]=q*scale;
            }
        }
    }
}
