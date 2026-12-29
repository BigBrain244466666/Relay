package com.relaymusic.player;
import java.io.*;
import java.util.Random;
public class StemEngineTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        StemEngine.FFT5120 fft=new StemEngine.FFT5120();
        Random rand=new Random(4096);
        float[] re=new float[5120],im=new float[5120];
        for(int i=0;i<re.length;i++){re[i]=rand.nextFloat();im[i]=rand.nextFloat();}
        float[] r=re.clone(),q=im.clone();
        fft.transform(r,q,false);fft.transform(r,q,true);
        for(int i=0;i<re.length;i++)check(Math.abs(re[i]-r[i])+Math.abs(im[i]-q[i])<2e-5);
        int[] count={0};
        StemAudio.Resampler res=new StemAudio.Resampler(48000,(l,h)->{check(Math.abs(l+h)<.0001);count[0]++;});
        for(int k=0;k<48000;k++)res.push(.3f,-.3f);
        res.finish();check(count[0]==44100);
        File temp=File.createTempFile("relay","pcm");
        try{
            StemAudio.Pair pair=new StemAudio.Pair(temp);
            try(StemAudio.Pair writing=pair){for(int i=0;i<4099;i++)writing.sample(1.2f,-1.2f,.6f,-.6f);}
            for(int bytes:new int[]{2,3}){
                ByteArrayOutputStream a=new ByteArrayOutputStream(),b=new ByteArrayOutputStream();
                pair.export(a,b,bytes==3,()->{});
                byte[] data=a.toByteArray();check(data.length==44+4099*2*bytes&&data.length==b.size());
                check(data[34]==8*bytes&&data[44+bytes-1]==126&&b.toByteArray()[44+bytes-1]==63);
            }
        }finally{temp.delete();}
        System.out.println("FFT, resampling, gain and 16/24-bit WAV tests passed");
        if(args.length>0)for(boolean fast:new boolean[]{false,true}){
            int[] n={0};double[] power={0,0};
            try(StemEngine engine=new StemEngine(new File(args[0]),!fast,(vl,vr,il,ir)->{
                check(Math.abs(vl+il-.5*Math.sin(n[0]*.018))<1e-5&&Math.abs(vr+ir-.4*Math.sin(n[0]*.045))<1e-5);
                power[0]+=vl*vl;power[1]+=ir*ir;n[0]++;
            },()->{},fast)){
                for(int i=0;i<270000;i++)engine.push((float)(.5*Math.sin(i*.018)),(float)(.4*Math.sin(i*.045)));
                engine.finish();check(n[0]==270000&&power[0]>0&&power[1]>0);
            }
            System.out.println((fast?"Fast":"Enhanced")+" stereo model passed across 270000 samples");
        }
    }
}
