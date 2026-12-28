package com.relaymusic.player;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
@UnstableApi final class EchoProcessor extends BaseAudioProcessor {
    private AudioDynamics.Echo echo;
    private AudioDynamics.Motion orbit;
    private volatile float width,depth,turns;
    void spatial(float w,float d,float t){depth=d;turns=t;width=w;}
    private volatile float wet=0,gain=1;
    void settings(float amount,float level){wet=Math.max(0,Math.min(1,amount));gain=Math.max(.25f,Math.min(2,level));}
    @Override protected AudioFormat onConfigure(AudioFormat format)throws UnhandledAudioFormatException {
        if(format.encoding!=C.ENCODING_PCM_16BIT)return AudioFormat.NOT_SET;
        return format.channelCount==1?new AudioFormat(format.sampleRate,2,format.encoding):format;
    }
    @Override protected void onFlush(){orbit=inputAudioFormat.sampleRate>0&&inputAudioFormat.channelCount<=2?new AudioDynamics.Motion(inputAudioFormat.sampleRate):null;echo=inputAudioFormat.sampleRate>0&&inputAudioFormat.channelCount>0?new AudioDynamics.Echo(inputAudioFormat.sampleRate,inputAudioFormat.channelCount):null;}
    @Override protected void onReset(){echo=null;orbit=null;}
    @Override public void queueInput(ByteBuffer input){
        boolean mono=inputAudioFormat.channelCount==1;
        ByteBuffer out=replaceOutputBuffer(input.remaining()*(mono?2:1)).order(ByteOrder.nativeOrder());
        input.order(ByteOrder.nativeOrder());
        float amount=wet,level=gain,w=width,d=depth,t=turns;
        if(orbit!=null){
            while(input.remaining()>=(mono?2:4)){
                short left=echo.process(input.getShort(),amount,level);
                short right=mono?left:echo.process(input.getShort(),amount,level);
                orbit.frame(left,right,w,d,t);
                out.putShort(orbit.l).putShort(orbit.r);
            }
        }else while(input.remaining()>=2)out.putShort(echo.process(input.getShort(),amount,level));
        while(input.hasRemaining())out.put(input.get());
        out.flip();
    }
}
