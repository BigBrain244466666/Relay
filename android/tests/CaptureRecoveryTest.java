package com.relaymusic.player;
public class CaptureRecoveryTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        CaptureRecovery r=new CaptureRecovery();check(r.canAttach(0));r.failed(100);check(!r.canAttach(599));check(r.canAttach(600));r.attached();check(!r.stalled(600,false));check(!r.stalled(3599,false));check(r.stalled(3600,false));r.failed(3600);check(!r.canAttach(4099));check(r.canAttach(4100));r.attached();check(!r.stalled(4100,false));check(r.stalled(7100,false));r.failed(7100);r.attached();check(!r.stalled(7600,false));check(!r.stalled(11000,false));check(!r.stalled(11001,true));check(!r.stalled(11002,false));check(r.stalled(14002,false));r.failed(14002);r.reset();check(r.canAttach(14003));check(!r.stalled(14003,false));r.resume();check(!r.stalled(17003,false));System.out.println("Capture recovery regression cases passed");
    }
}
