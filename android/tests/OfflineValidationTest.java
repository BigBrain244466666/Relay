package com.relaymusic.player;
public class OfflineValidationTest {
    interface Checked { void run() throws Exception; }
    static void reject(Checked c)throws Exception{try{c.run();throw new AssertionError("Incomplete file accepted");}catch(java.io.IOException expected){}}
    public static void main(String[] args)throws Exception{
        reject(()->OfflineValidation.duration(3600,1800));
        reject(()->OfflineValidation.duration(7200,1800));
        OfflineValidation.duration(3600,3599.6);
        OfflineValidation.duration(0,1800);
        reject(()->OfflineValidation.duration(0,0));
        reject(()->OfflineValidation.duration(0,Double.NaN));
        reject(()->OfflineValidation.size(72000000,36000000,100000000));
        reject(()->OfflineValidation.size(-1,0,100000000));
        reject(()->OfflineValidation.size(-1,100000001,100000000));
        OfflineValidation.size(72000000,72000000,100000000);
        OfflineValidation.size(-1,72000000,100000000);
        System.out.println("11 offline completeness regression cases passed");
    }
}
