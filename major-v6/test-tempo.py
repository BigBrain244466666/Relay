"""Device-free numerical verification of the FFmpeg filter used by the Rust stream.
Does not test Rodio, Rust compilation or speakers."""
import subprocess, array, math
for tempo in (.5,.75,1,1.25,2):
    raw=subprocess.check_output(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:sample_rate=48000:duration=3','-af',f'atempo={tempo:.6f}','-ac','1','-ar','48000','-f','s16le','pipe:1'])
    x=array.array('h',raw);seconds=len(x)/48000
    middle=x[4800:-4800]
    crossings=sum(a<=0<b for a,b in zip(middle,middle[1:]))
    hz=crossings*48000/len(middle)
    assert abs(seconds-3/tempo)<.12,(tempo,seconds)
    assert abs(hz-440)<2,(tempo,hz)
    assert max(map(abs,x))<32767
    print(f'{tempo:.2f}x: {seconds:.3f}s, {hz:.2f}Hz')
