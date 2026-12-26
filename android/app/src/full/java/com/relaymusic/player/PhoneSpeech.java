package com.relaymusic.player;

import android.media.*;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Only loaded after explicit consent. Decode a bounded window, never the full song. */
final class PhoneSpeech {
    static final String BASE="https://huggingface.co/csukuangfj/sherpa-onnx-whisper-tiny.en/resolve/main/tiny.en-";
    final Consumer<String> status;
    final AtomicBoolean cancel;
    final File dir;
    PhoneSpeech(Library lib,Consumer<String> progress,AtomicBoolean stop){
        dir=new File(lib.context.getNoBackupFilesDir(),"whisper-en");
        status=progress;cancel=stop;
    }
    void check() throws IOException {
        if(cancel.get()||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Transcription cancelled");
    }
    String asset(String part,int size,String expected)throws Exception {
        check();
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("Model storage unavailable");
        File file=new File(dir,part),tmp=new File(dir,part+".part");
        boolean download=file.length()!=size;
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        HttpURLConnection http=null;
        try{
            if(download){
                status.accept("Downloading "+part+"…");
                http=(HttpURLConnection)new URL(BASE+part).openConnection();
                http.setConnectTimeout(15000);http.setReadTimeout(25000);
                if(http.getResponseCode()!=200)throw new IOException("Model download failed. Check the connection and retry.");
            }
            try(InputStream in=download?http.getInputStream():new FileInputStream(file);
                OutputStream out=download?new FileOutputStream(tmp):null){
                byte[] bytes=new byte[65536];int n,total=0,last=0;
                while((n=in.read(bytes))!=-1){
                    check();total+=n;if(total>size)throw new IOException("Unexpected model size");
                    digest.update(bytes,0,n);
                    if(download){
                        out.write(bytes,0,n);
                        if(total-last>=2097152){status.accept(part+"  "+(100L*total/size)+"%");last=total;}
                    }
                }
            }
            StringBuilder sum=new StringBuilder();
            for(byte b:digest.digest())sum.append(String.format(Locale.ROOT,"%02x",b&255));
            if(!expected.equals(sum.toString())){if(!download)file.delete();throw new IOException("Speech model verification failed. Please retry.");}
            if(download&&!tmp.renameTo(file))throw new IOException("Could not save speech model");
            return file.getAbsolutePath();
        } finally{if(http!=null)http.disconnect();tmp.delete();}
    }
    static synchronized String run(Library lib,String id,Consumer<String> status,AtomicBoolean stop)throws Exception {
        PhoneSpeech job=new PhoneSpeech(lib,status,stop);
        OfflineRecognizerConfig config=new OfflineRecognizerConfig();
        OfflineModelConfig model=config.getModelConfig();
        OfflineWhisperModelConfig w=model.getWhisper();
        w.setEncoder(job.asset("encoder.int8.onnx",12937772,"0ce578b827c94a961aacb8fa14b02f096504b337e5c94be37c36238cbe3e8bc6"));
        w.setDecoder(job.asset("decoder.int8.onnx",89853865,"06c0e6ff6348d427e51839219d1c886c18cfdf411e629e33f5e1679bff9c1527"));
        model.setTokens(job.asset("tokens.txt",835554,"306cd27f03c1a714eca7108e03d66b7dc042abe8c258b44c199a7ed9838dd930"));
        w.setLanguage("en");w.setTask("transcribe");model.setNumThreads(2);model.setModelType("whisper");
        job.check();status.accept("Loading Whisper…");
        OfflineRecognizer engine=new OfflineRecognizer(null,config);
        try{return job.decode(lib,id,engine);}finally{engine.release();}
    }
    final float[] samples=new float[16000*9];
    int count,quiet;long frames;double energy;
    final StringBuilder lyrics=new StringBuilder();
    void emit(OfflineRecognizer engine)throws IOException {
        check();long start=frames-count;
        if(count>=4000&&energy/count>0.00001){
            status.accept("Listening on this phone · "+(frames/16000)+"s processed");
            OfflineStream stream=engine.createStream();
            try{
                stream.acceptWaveform(Arrays.copyOf(samples,count),16000);
                engine.decode(stream);check();
                String text=engine.getResult(stream).getText().replaceAll("\\s+"," ").trim();
                if(!text.isEmpty())lyrics.append(String.format(Locale.ROOT,"[%02d:%05.2f]%s%n",start/960000,(start%960000)/16000.0,text));
                if(lyrics.length()>1499000)throw new IOException("Transcript exceeds the editor limit.");
            }finally{stream.release();}
        }
        count=quiet=0;energy=0;
    }
    String decode(Library lib,String id,OfflineRecognizer engine)throws Exception {
        MediaExtractor extractor=new MediaExtractor();MediaCodec codec=null;
        try{
            if(DeviceMusic.isDevice(id))extractor.setDataSource(lib.context,DeviceMusic.uri(id),null);
            else extractor.setDataSource(lib.audio(id).getAbsolutePath());
            MediaFormat fmt=null;
            for(int i=0;i<extractor.getTrackCount();i++){
                MediaFormat f=extractor.getTrackFormat(i);
                if(f.getString(MediaFormat.KEY_MIME).startsWith("audio/")){fmt=f;extractor.selectTrack(i);break;}
            }
            if(fmt==null)throw new IOException("No supported audio track");
            codec=MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt,null,null,0);codec.start();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            boolean eos=false,floating=false;int rate=fmt.getInteger("sample-rate"),channels=fmt.getInteger("channel-count"),phase=0,stalled=0;
            float mix=0;int group=0;
            while(true){
                check();
                if(!eos){
                    int i=codec.dequeueInputBuffer(5000);
                    if(i>=0){
                        ByteBuffer in=codec.getInputBuffer(i);in.clear();
                        int n=extractor.readSampleData(in,0);eos=n<0;
                        codec.queueInputBuffer(i,0,Math.max(0,n),eos?0:extractor.getSampleTime(),eos?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                        if(!eos)extractor.advance();
                    }
                }
                int index=codec.dequeueOutputBuffer(info,10000);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat f=codec.getOutputFormat();rate=f.getInteger("sample-rate");channels=f.getInteger("channel-count");
                    int encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                    floating=encoding==AudioFormat.ENCODING_PCM_FLOAT;
                    if(!floating&&encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("Unsupported PCM encoding");
                }
                if(index<0){if(++stalled>1000)throw new IOException("Audio decoder stalled");continue;}
                stalled=0;
                try{
                    if(rate<1000||channels<1)throw new IOException("Bad audio format");
                    if(info.size>0){
                        ByteBuffer data=codec.getOutputBuffer(index).order(ByteOrder.nativeOrder());
                        while(data.remaining()>=channels*(floating?4:2)){
                            float value=0;for(int c=0;c<channels;c++)value+=floating?data.getFloat():data.getShort()/32768f;
                            mix+=value/channels;group++;phase+=16000;
                            if(phase<rate)continue;
                            float v=mix/group;group=0;mix=0;
                            while(phase>=rate){
                                phase-=rate;samples[count++]=v;energy+=v*v;frames++;
                                quiet=Math.abs(v)<.012f?quiet+1:0;
                                if(count==samples.length||count>=48000&&quiet>=3200)emit(engine);
                            }
                        }
                    }
                }finally{codec.releaseOutputBuffer(index,false);}
                if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)break;
            }
            emit(engine);
            if(lyrics.length()==0)throw new IOException("No clear English vocals detected.");
            return lyrics.toString();
        }finally{extractor.release();if(codec!=null)codec.release();}
    }
}
