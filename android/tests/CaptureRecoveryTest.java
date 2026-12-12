package com.relaymusic.player;
public class CaptureRecoveryTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        CaptureRecovery r=new CaptureRecovery();check(r.canAttach(0));r.failed(100);check(!r.canAttach(599));check(r.canAttach(600));r.failed(600);check(!r.canAttach(1599));check(r.canAttach(1600));r.attached();
        long now=1600;
        for(long gap:new long[]{3000,6000,12000,24000,30000,30000}){check(!r.stalled(now,false));check(!r.stalled(now+gap-1,false));check(r.stalled(now+gap,false));r.failed(now+gap);check(!r.canAttach(now+gap+499));now+=gap+500;check(r.canAttach(now));r.attached();}
        check(!r.stalled(now,true));check(!r.stalled(now+1,false));check(r.stalled(now+3001,false));r.resume();check(r.canAttach(now+3002));check(!r.stalled(now+3002,false));
        System.out.println("Capture recovery backoff and repeated recovery cases passed");
    }
}
