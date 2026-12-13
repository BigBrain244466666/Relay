package com.relaymusic.player;
import android.content.Context;
import android.media.*;
import android.net.Uri;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.io.File;
/** Local-only, bounded analysis. No microphone, online download or modification of audio. */
final class TrackLevel {
    static float measure(Context context,File file,Uri uri){
        MediaExtractor ex=new MediaExtractor();MediaCodec codec=null;boolean started=false;
        try{
            if(file!=null)ex.setDataSource(file.getAbsolutePath());else if(uri!=null)ex.setDataSource(context,uri,null);else return 1;
            MediaFormat format=null;String mime=null;
            for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);String m=f.getString(MediaFormat.KEY_MIME);if(m!=null&&m.startsWith("audio/")){ex.selectTrack(i);format=f;mime=m;break;}}
            if(format==null)return 1;
            long duration=format.containsKey(MediaFormat.KEY_DURATION)?format.getLong(MediaFormat.KEY_DURATION):0;
            long from=duration>40_000_000L?Math.min(120_000_000L,duration/8):0;
            if(from>0)ex.seekTo(from,MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec=MediaCodec.createDecoderByType(mime);codec.configure(format,null,null,0);codec.start();started=true;
            int channels=format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),rate=format.getInteger(MediaFormat.KEY_SAMPLE_RATE),encoding=AudioFormat.ENCODING_PCM_16BIT;
            AudioDynamics.Meter meter=new AudioDynamics.Meter(Math.max(1,rate*channels/4));
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();boolean inputDone=false;long deadline=System.nanoTime()+2_000_000_000L;int samples=0;long begin=-1;
            while(System.nanoTime()<deadline&&!Thread.currentThread().isInterrupted()){
                if(!inputDone){int i=codec.dequeueInputBuffer(2000);if(i>=0){ByteBuffer b=codec.getInputBuffer(i);if(b==null)break;b.clear();int n=ex.readSampleData(b,0);long t=ex.getSampleTime();if(n<0||t>from+25_000_000L){codec.queueInputBuffer(i,0,0,Math.max(0,t),MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true;}else{codec.queueInputBuffer(i,0,n,t,0);ex.advance();}}}
                int j=codec.dequeueOutputBuffer(info,2000);
                if(j==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){MediaFormat f=codec.getOutputFormat();encoding=f.containsKey(MediaFormat.KEY_PCM_ENCODING)?f.getInteger(MediaFormat.KEY_PCM_ENCODING):AudioFormat.ENCODING_PCM_16BIT;if(encoding!=AudioFormat.ENCODING_PCM_16BIT&&encoding!=AudioFormat.ENCODING_PCM_FLOAT)return 1;}
                else if(j>=0){ByteBuffer b=codec.getOutputBuffer(j);if(b!=null&&info.size>0){b.order(ByteOrder.nativeOrder());b.position(info.offset);b.limit(info.offset+info.size);if(begin<0)begin=info.presentationTimeUs;if(encoding==AudioFormat.ENCODING_PCM_FLOAT){while(b.remaining()>=4){meter.add(b.getFloat());samples++;}}else{while(b.remaining()>=2){meter.add(b.getShort()/32768f);samples++;}}}codec.releaseOutputBuffer(j,false);if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0||begin>=0&&info.presentationTimeUs-begin>=20_000_000L)break;}
            }
            return samples>=rate*channels/2?meter.gain():1;
        }catch(Exception e){return 1;}finally{if(codec!=null){if(started)try{codec.stop();}catch(Exception ignored){}try{codec.release();}catch(Exception ignored){}}try{ex.release();}catch(Exception ignored){}}
    }
}
