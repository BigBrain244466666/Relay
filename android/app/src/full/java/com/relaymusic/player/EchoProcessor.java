package com.relaymusic.player;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
@UnstableApi final class EchoProcessor extends BaseAudioProcessor {
    private AudioDynamics.Echo echo;
    private volatile float wet=0,gain=1;
    void settings(float amount,float level){wet=Math.max(0,Math.min(1,amount));gain=Math.max(.25f,Math.min(2,level));}
    @Override protected AudioFormat onConfigure(AudioFormat format)throws UnhandledAudioFormatException {
        if(format.encoding!=C.ENCODING_PCM_16BIT)return AudioFormat.NOT_SET;
        return format;
    }
    @Override protected void onFlush(){echo=inputAudioFormat.sampleRate>0&&inputAudioFormat.channelCount>0?new AudioDynamics.Echo(inputAudioFormat.sampleRate,inputAudioFormat.channelCount):null;}
    @Override protected void onReset(){echo=null;}
    @Override public void queueInput(ByteBuffer input){ByteBuffer output=replaceOutputBuffer(input.remaining()).order(ByteOrder.nativeOrder());input.order(ByteOrder.nativeOrder());float amount=wet,level=gain;while(input.remaining()>=2){short s=input.getShort();output.putShort(echo==null?s:echo.process(s,amount,level));}while(input.hasRemaining())output.put(input.get());output.flip();}
}
