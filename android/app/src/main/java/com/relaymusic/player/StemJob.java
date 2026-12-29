package com.relaymusic.player;

import android.content.*;
import android.media.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class StemJob {
    interface Status{void update(String message,int percent);}
    private static final String ORIGINAL="3c4b5b9b05090fdf238f38ba5046813982d50e2a652e9cb3324ea79720c3c9c8";
    private static final String MOBILE="01fc9455dfacc86540107f2563286b65601ee1bc9938499094acb7838e6d527a";
    private static final long SIZE=59074342;
    private static final String NAME="UVR-MDX-NET-Inst_HQ_4.onnx";
    final Context context;
    final Status status;
    final AtomicBoolean stop=new AtomicBoolean();
    volatile HttpURLConnection active;
    final File model;
    private long duration;
    private int last=-1;
    StemJob(Context c,Status status){
        context=c.getApplicationContext();this.status=status;
        model=new File(context.getNoBackupFilesDir(),"relay-hq4-128.onnx");
    }
    void cancel(){stop.set(true);HttpURLConnection c=active;if(c!=null)new Thread(c::disconnect).start();}
    void check()throws IOException{
        if(stop.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Cancelled");
    }
    static String hash(File f)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] b=new byte[65536];
        try(InputStream in=new FileInputStream(f)){int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}
        StringBuilder hex=new StringBuilder();for(byte v:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",v&255));
        return hex.toString();
    }
    static void prepareModel(File temp)throws Exception{
        if(temp.length()!=SIZE||!ORIGINAL.equals(hash(temp)))throw new IOException("The download did not pass verification.");
        // Only change the pinned graph's input and output time dimensions, 256 to 128.
        // No weights, frequency dimensions or operator settings change.
        try(RandomAccessFile f=new RandomAccessFile(temp,"rw")){
            for(long offset:new long[]{59074291L,59074337L}){f.seek(offset);f.write(1);}
        }
        if(!MOBILE.equals(hash(temp)))throw new IOException("Model preparation failed.");
    }
    private void ensureModel()throws Exception{
        if(model.length()==SIZE){
            if(MOBILE.equals(hash(model)))return;
            model.delete();throw new IOException("Damaged model removed. Retry to download it again.");
        }
        File part=new File(model.getPath()+".part");
        try{
            URL url=new URL("https://github.com/TRvlvr/model_repo/releases/download/all_public_uvr_models/"+NAME);
            for(int round=0;round<2;round++){
                check();status.update(round==0?"Downloading separation model":"Retrying model download",0);
                try{
                    HttpURLConnection c=(HttpURLConnection)url.openConnection();active=c;
                    c.setConnectTimeout(15000);c.setReadTimeout(25000);
                    try{
                        if(c.getResponseCode()!=200||!"https".equals(c.getURL().getProtocol()))throw new IOException("Could not download model.");
                        try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(part)){
                            int n,prev=-1;long count=0;byte[] buf=new byte[65536];
                            while((n=in.read(buf))!=-1){
                                check();count+=n;if(count>SIZE)throw new IOException("Unexpected model size.");
                                out.write(buf,0,n);int pct=(int)(count*100/SIZE);
                                if(prev!=pct){status.update("Downloading model · "+pct+"%",pct);prev=pct;}
                            }
                        }
                    }finally{active=null;c.disconnect();}
                    prepareModel(part);check();
                    if(!part.renameTo(model))throw new IOException("Could not save the model.");
                    return;
                }catch(IOException error){
                    check();if(round>0)throw new IOException("Model download failed. Check connection and free space, then retry.",error);
                }
            }
        }finally{part.delete();}
    }

    Uri[] run(Uri source,Uri tree,String title,boolean enhance,boolean high)throws Exception{
        File scratch=new File(context.getCacheDir(),"relay-separation.pcm");
        if(scratch.exists()&&!scratch.delete())throw new IOException("Could not clear the previous temporary file.");
        MediaExtractor extractor=new MediaExtractor();
        try{
            status.update("Checking audio…",-1);
            if("file".equals(source.getScheme()))extractor.setDataSource(source.getPath());
            else extractor.setDataSource(context,source,null);
            MediaFormat format=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat candidate=extractor.getTrackFormat(i);
                if(candidate.getString(MediaFormat.KEY_MIME).startsWith("audio/")){format=candidate;extractor.selectTrack(i);break;}
            }
            if(format==null)throw new IOException("No readable audio track.");
            duration=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION):0;
            long need=67108864L+(model.length()==SIZE?0:SIZE)+Math.max(1,duration/1000000)*705600L;
            if(context.getCacheDir().getUsableSpace()<need)throw new IOException("Free at least "+(need/1000000+1)+" MB on the phone for temporary files.");
            check();ensureModel();check();status.update("Loading the model…",-1);
            StemAudio.Pair files=new StemAudio.Pair(scratch);
            try(StemAudio.Pair writer=files;StemEngine e=new StemEngine(model,enhance,writer,this::check)){
                status.update("Separating the first section…",-1);
                decode(extractor,format,e);e.finish();
            }
            check();status.update("Saving both WAV files…",-1);
            return save(files,tree,title,high);
        }finally{extractor.release();scratch.delete();}
    }
    private void decode(MediaExtractor input,MediaFormat fmt,StemEngine engine)throws Exception{
        String mime=fmt.getString(MediaFormat.KEY_MIME);
        ByteBuffer pcm;
        if(MediaFormat.MIMETYPE_AUDIO_RAW.equals(mime)){
            pcm=ByteBuffer.allocateDirect(1048576).order(ByteOrder.LITTLE_ENDIAN);
            StemAudio.Resampler res=new StemAudio.Resampler(fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE),engine::push);
            while(true){
                check();pcm.clear();int n=input.readSampleData(pcm,0);if(n<0)break;
                pcm.position(0);pcm.limit(n);feed(pcm,fmt,res,engine);input.advance();
            }
            res.finish();return;
        }
        MediaCodec codec=MediaCodec.createDecoderByType(mime);
        try{
            codec.configure(fmt,null,null,0);codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean ended=false;int stalled=0,rate=0;
            StemAudio.Resampler res=null;MediaFormat output=null;
            while(true){
                check();boolean queued=false;
                if(!ended){
                    int i=codec.dequeueInputBuffer(0);
                    if(i>=0){
                        ByteBuffer data=codec.getInputBuffer(i);data.clear();int n=input.readSampleData(data,0);
                        ended=n<0;codec.queueInputBuffer(i,0,Math.max(0,n),ended?0:input.getSampleTime(),ended?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                        if(!ended)input.advance();queued=true;
                    }
                }
                int i=codec.dequeueOutputBuffer(info,queued?0:10000);
                if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED)output=codec.getOutputFormat();
                if(i<0){if(!queued&&++stalled>1000)throw new IOException("Audio decoder stalled.");continue;}
                stalled=0;
                try{
                    if(info.size>0&&(info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                        if(output==null)output=codec.getOutputFormat();
                        int hz=output.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                        if(res==null||hz!=rate){
                            if(res!=null)res.finish();rate=hz;res=new StemAudio.Resampler(rate,engine::push);
                        }
                        pcm=codec.getOutputBuffer(i).order(ByteOrder.LITTLE_ENDIAN);
                        pcm.position(info.offset);pcm.limit(info.offset+info.size);feed(pcm,output,res,engine);
                    }
                }finally{codec.releaseOutputBuffer(i,false);}
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
            }
            if(res!=null)res.finish();
        }finally{codec.release();}
    }
    private static float sample(ByteBuffer b,int encoding){
        switch(encoding){
            case AudioFormat.ENCODING_PCM_FLOAT:return b.getFloat();
            case AudioFormat.ENCODING_PCM_8BIT:return ((b.get()&255)-128)/128f;
            case AudioFormat.ENCODING_PCM_24BIT_PACKED:return ((b.get()&255)|((b.get()&255)<<8)|(b.get()<<16))/8388608f;
            case AudioFormat.ENCODING_PCM_32BIT:return b.getInt()/2147483648f;
            default:return b.getShort()/32768f;
        }
    }
    private void feed(ByteBuffer b,MediaFormat fmt,StemAudio.Resampler res,StemEngine engine)throws Exception{
        int channels=fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
        if(channels<1||channels>2)throw new IOException("Choose a mono or stereo track.");
        int enc=fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)?fmt.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
        int bytes;
        switch(enc){
            case AudioFormat.ENCODING_PCM_8BIT:bytes=1;break;
            case AudioFormat.ENCODING_PCM_16BIT:bytes=2;break;
            case AudioFormat.ENCODING_PCM_24BIT_PACKED:bytes=3;break;
            case AudioFormat.ENCODING_PCM_32BIT:case AudioFormat.ENCODING_PCM_FLOAT:bytes=4;break;
            default:throw new IOException("Unsupported PCM format.");
        }
        if(b.remaining()%(channels*bytes)!=0)throw new IOException("Incomplete audio frame.");
        while(b.hasRemaining()){
            float l=sample(b,enc),r=channels==1?l:sample(b,enc);res.push(l,r);
        }
        int seconds=(int)(engine.written/44100);
        if(seconds!=last&&seconds>0){
            int pct=duration>0?(int)Math.min(99,engine.written*100000000L/44100/duration):-1;
            status.update("Separated "+seconds+" s"+(pct>=0?" · "+pct+"%":""),pct);last=seconds;
        }
    }
    private Uri[] save(StemAudio.Pair files,Uri tree,String title,boolean high)throws Exception{
        ContentResolver cr=context.getContentResolver();
        Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
        String safe=title.replaceAll("[^\\p{L}\\p{M}\\p{N} ._-]"," ").trim();
        if(safe.length()>46)safe=safe.substring(0,46).trim();
        String stem=(safe.isEmpty()?"Relay":safe)+" "+UUID.randomUUID().toString().substring(0,6);
        Uri[] names=new Uri[2];boolean complete=false;
        try{
            for(int i=0;i<2;i++){
                names[i]=DocumentsContract.createDocument(cr,folder,"audio/wav",stem+(i==0?" - Vocals.wav":" - Instrumental.wav"));
                if(names[i]==null)throw new IOException("Choose a writable folder with enough space.");
            }
            try(OutputStream a=cr.openOutputStream(names[0],"w");OutputStream b=cr.openOutputStream(names[1],"w")){
                if(a==null||b==null)throw new IOException("Could not open the destination.");
                files.export(a,b,high,this::check);
            }
            check();complete=true;return names;
        }finally{
            if(!complete)for(Uri uri:names)if(uri!=null)try{DocumentsContract.deleteDocument(cr,uri);}catch(Exception ignored){}
        }
    }
}
