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
    final String base;
    final String modelName;
    final Consumer<String> status;
    final AtomicBoolean cancel;
    final File dir;
    PhoneSpeech(Library lib,Consumer<String> progress,AtomicBoolean stop){
        modelName=choice(lib);
        base="https://huggingface.co/csukuangfj/sherpa-onnx-whisper-"+modelName+".en/resolve/main/"+modelName+".en-";
        dir=new File(lib.context.getNoBackupFilesDir(),"whisper-en"+("tiny".equals(modelName)?"":"-"+modelName));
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
                http=(HttpURLConnection)new URL(base+part).openConnection();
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
    // Cache completed drafts separately from the user's edited lyrics. Never reuse
    // one after a replacement or when the original can no longer be accessed.
    static String choice(Library lib){
        return new String[]{"tiny","base","small"}[Math.min(2,Math.max(0,lib.prefs.getInt("whisperSize",0)))];
    }
    static File draft(Library lib,String id,boolean filterBass){
        try{
            android.system.StructStat st;
            if(DeviceMusic.isDevice(id)){
                try(android.os.ParcelFileDescriptor fd=lib.context.getContentResolver().openFileDescriptor(DeviceMusic.uri(id),"r")){
                    st=android.system.Os.fstat(fd.getFileDescriptor());
                }
            }else st=android.system.Os.stat(lib.audio(id).getAbsolutePath());
            if(st.st_size<=0||st.st_mtime<=0)return null;
            String key="en2:"+choice(lib)+":"+filterBass+":"+id+":"+st.st_dev+":"+st.st_ino+":"+st.st_size+":"+st.st_mtime+":"+(android.os.Build.VERSION.SDK_INT>=27?st.st_mtim.tv_nsec:0);
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8"));
            String name=android.util.Base64.encodeToString(digest,android.util.Base64.NO_WRAP|android.util.Base64.URL_SAFE);
            return new File(new File(lib.context.getCacheDir(),"speech-drafts"),name);
        }catch(Exception unavailable){return null;}
    }
    static void saveDraft(File target,String value){
        if(target==null)return;
        File tmp=null;
        try{
            File folder=target.getParentFile();folder.mkdirs();
            tmp=File.createTempFile("draft",".tmp",folder);
            java.nio.file.Files.write(tmp.toPath(),value.getBytes("UTF-8"));
            if(!tmp.renameTo(target))return;
            File[] files=folder.listFiles();
            if(files==null)return;
            Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());
            long size=0;
            for(int i=0;i<files.length;i++){
                size+=files[i].length();
                if(i>=24||size>8388608)files[i].delete();
            }
        }catch(Exception ignored){}finally{if(tmp!=null)tmp.delete();}
    }
    static synchronized String run(Library lib,String id,Consumer<String> status,AtomicBoolean stop,boolean force,boolean filterBass)throws Exception {
        PhoneSpeech job=new PhoneSpeech(lib,status,stop);job.filterBass=filterBass;
        job.check();
        File draft=draft(lib,id,filterBass);
        if(!force&&draft!=null&&draft.length()>0&&draft.length()<6000000){
            try{
                String value=new String(java.nio.file.Files.readAllBytes(draft.toPath()),"UTF-8");
                if(!value.isEmpty()&&value.length()<=1499000){job.check();return value;}
            }catch(InterruptedIOException cancel){throw cancel;}catch(IOException ignored){}
        }
        OfflineRecognizerConfig config=new OfflineRecognizerConfig();
        OfflineModelConfig model=config.getModelConfig();
        OfflineWhisperModelConfig w=model.getWhisper();
        if(job.modelName.equals("base")){
            w.setEncoder(job.asset("encoder.int8.onnx",29120534,"ef6b936f4c9b1d90a3b68634b60c4ed8576b26172b33c2535ec0e933c9edb823"));
            w.setDecoder(job.asset("decoder.int8.onnx",130669978,"f7162ad6db2dbef16cfaeaa7f945b9d7dd9c1b8d472f6aca82f2273d185e4d41"));
        }else if(job.modelName.equals("small")){
            w.setEncoder(job.asset("encoder.int8.onnx",112442483,"8bdac288f369aa94ee2194059238c465ed82ea9d47ee8fa4a8c0a891873e462f"));
            w.setDecoder(job.asset("decoder.int8.onnx",262223042,"710ccf890e10f3faa15f51ec346081a2723c9f3adb6e4da81c6573a5a6f877fb"));
        }else{
        w.setEncoder(job.asset("encoder.int8.onnx",12937772,"0ce578b827c94a961aacb8fa14b02f096504b337e5c94be37c36238cbe3e8bc6"));
        w.setDecoder(job.asset("decoder.int8.onnx",89853865,"06c0e6ff6348d427e51839219d1c886c18cfdf411e629e33f5e1679bff9c1527"));
        }
        model.setTokens(job.asset("tokens.txt",835554,"306cd27f03c1a714eca7108e03d66b7dc042abe8c258b44c199a7ed9838dd930"));
        w.setLanguage("en");w.setTask("transcribe");model.setNumThreads(Math.min(Runtime.getRuntime().availableProcessors(),Runtime.getRuntime().availableProcessors()>=6?3:2));model.setModelType("whisper");
        job.check();status.accept("Loading Whisper…");
        OfflineRecognizer engine=new OfflineRecognizer(null,config);
        String value;
        try{value=job.decode(lib,id,engine);}finally{engine.release();}
        job.check();
        if(draft!=null&&draft.equals(draft(lib,id,filterBass)))saveDraft(draft,value);
        return value;
    }
    final float[] samples=new float[16000*9];
    boolean filterBass;
    int count,quiet;long frames;
    final StringBuilder lyrics=new StringBuilder();
    // Find a quiet 40 ms seam near a desired phrase boundary.
    int seam(int lo,int hi){
        int best=lo;double min=Double.MAX_VALUE;
        for(int i=lo;i<=hi&&i+320<=count;i+=160){
            double e=0;
            for(int k=i-320;k<i+320;k++)e+=samples[k]*samples[k];
            if(e<min){min=e;best=i;}
        }
        return best;
    }
    void emit(OfflineRecognizer engine)throws IOException {
        check();long start=frames-count;
        int n=count==samples.length?seam(16000*6,count-320):count;
        double power=0;int onset=-1,last=0;
        for(int i=0;i<n;i+=320){
            double block=0;
            for(int k=i;k<Math.min(n,i+320);k++)block+=samples[k]*samples[k];
            power+=block;
            if(block>.01){if(onset<0)onset=i;last=Math.min(n,i+320);}
        }
        if(n>=4000&&power/n>.00001&&onset>=0){
            status.accept("Listening on this phone · "+((start+n)/16000)+"s processed");
            OfflineStream stream=engine.createStream();
            try{
                stream.acceptWaveform(Arrays.copyOf(samples,n),16000);
                engine.decode(stream);check();
                String text=engine.getResult(stream).getText().replaceAll("\\s+"," ").trim();
                if(!text.isEmpty()){
                    String[] words=text.split(" ");
                    // Tiny English has no guaranteed token times. For a long phrase
                    // anchor the second line near a measured energy minimum.
                    int mid=words.length/2;
                    if(words.length>=9&&last-onset>64000){
                        int center=(onset+last)/2;
                        int split=seam(center-8000,center+8000);
                        lyrics.append(CaptionText.mark((start+onset)/16000.0)).append(String.join(" ",Arrays.copyOfRange(words,0,mid))).append('\n');
                        lyrics.append(CaptionText.mark((start+split)/16000.0)).append(String.join(" ",Arrays.copyOfRange(words,mid,words.length))).append('\n');
                    }else lyrics.append(CaptionText.mark((start+onset)/16000.0)).append(text).append('\n');
                    if(n-last>=4800||n<samples.length&&count==n&&quiet>=3200)
                        lyrics.append(CaptionText.mark((start+last)/16000.0)).append('\n');
                }
                if(lyrics.length()>1499000)throw new IOException("Transcript exceeds the editor limit.");
            }finally{stream.release();}
        }
        count-=n;
        if(count>0)System.arraycopy(samples,n,samples,0,count);
        quiet=0;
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
            float mix=0,previous=0,high=0;int group=0;
            while(true){
                check();
                boolean queued=false;
                if(!eos){
                    int i=codec.dequeueInputBuffer(0);
                    if(i>=0){
                        ByteBuffer in=codec.getInputBuffer(i);in.clear();
                        int n=extractor.readSampleData(in,0);eos=n<0;
                        codec.queueInputBuffer(i,0,Math.max(0,n),eos?0:extractor.getSampleTime(),eos?MediaCodec.BUFFER_FLAG_END_OF_STREAM:0);
                        queued=true;if(!eos)extractor.advance();
                    }
                }
                int index=codec.dequeueOutputBuffer(info,queued?0:10000);
                if(index==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    MediaFormat f=codec.getOutputFormat();rate=f.getInteger("sample-rate");channels=f.getInteger("channel-count");
                    int encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;
                    floating=encoding==AudioFormat.ENCODING_PCM_FLOAT;
                    if(!floating&&encoding!=AudioFormat.ENCODING_PCM_16BIT)throw new IOException("Unsupported PCM encoding");
                }
                if(index<0){if(!queued&&++stalled>1000)throw new IOException("Audio decoder stalled");continue;}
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
                                phase-=rate;
                                float sample=v;
                                if(filterBass){high=.962f*(high+v-previous);previous=v;sample=high;}
                                samples[count++]=sample;frames++;
                                quiet=Math.abs(sample)<.012f?quiet+1:0;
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
