package com.relaymusic.player;
public class HeadphonePolicyTest {
    static int count;
    static void check(boolean v){count++;if(!v)throw new AssertionError("Headphone case "+count);}
    public static void main(String[] args){
        HeadphonePolicy p=new HeadphonePolicy();p.initialize(false);
        check(p.update(false,true)==0); // charger / repeated speaker event
        check(p.update(true,true)==0); // initial connection while playing
        check(p.update(true,true)==0); // unrelated USB event
        check(p.update(false,true)==1 && p.waiting());
        check(p.update(false,false)==0 && p.waiting());
        check(p.update(true,false)==2 && !p.waiting());
        check(p.update(false,false)==0 && !p.waiting());
        check(p.update(true,false)==0); // manual pause
        check(p.update(false,true)==1);p.cancel();
        check(p.update(true,false)==0); // manual override, replacement or stop
        check(p.update(false,true)==1);check(p.update(true,false)==2);
        check(p.update(true,false)==0); // duplicate reconnect
        System.out.println("Headphone policy: "+count+" assertions passed");
    }
}
