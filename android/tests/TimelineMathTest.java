package com.relaymusic.player;
public final class TimelineMathTest {
    static void eq(int actual,int expected){if(actual!=expected)throw new AssertionError(actual+" != "+expected);}
    public static void main(String[] args){
        // Reproduce the prior bug: multiplication wraps before the long division.
        int hour=3600000, slider=750;
        if(hour*slider/1000L>=0)throw new AssertionError("Expected old overflow");
        eq(TimelineMath.target(hour,750,1000),2700000);
        eq(TimelineMath.target(hour,600,1000),2160000);
        eq(TimelineMath.target(7200000,500,1000),3600000);
        for(int d:new int[]{180000,1800000,3600000,7200000,86400000,Integer.MAX_VALUE}){
            int previous=-1;
            for(int i=0;i<=1000;i++){
                int p=TimelineMath.target(d,i,1000);
                if(p<previous||p<0||p>d)throw new AssertionError("Nonmonotonic target");
                eq(p,(int)((long)d*i/1000));previous=p;
                int back=TimelineMath.progress(d,p,1000);
                if(back<i-1||back>i)throw new AssertionError("Round trip error");
            }
        }
        eq(TimelineMath.target(hour,-1,1000),0);eq(TimelineMath.target(hour,1001,1000),hour);
        eq(TimelineMath.target(0,100,1000),0);eq(TimelineMath.offset(Integer.MAX_VALUE,Integer.MAX_VALUE-2,30000),Integer.MAX_VALUE);
        eq(TimelineMath.offset(hour,1,-30000),0);eq(TimelineMath.offset(hour,1800000,30000),1830000);
        eq(TimelineMath.clamp(Long.MAX_VALUE, hour),hour);
        eq(TimelineMath.clamp(Long.MAX_VALUE,0),Integer.MAX_VALUE);
        eq(TimelineMath.clamp(Long.MIN_VALUE,hour),0);
        eq(TimelineMath.millis(2700),2700000);
        eq(TimelineMath.millis(Double.NaN),0);
        eq(TimelineMath.millis(Double.POSITIVE_INFINITY),Integer.MAX_VALUE);
        eq(TimelineMath.millis(2147484),Integer.MAX_VALUE);
        System.out.println("Timeline overflow and long-duration seek regression tests passed (6,006 slider positions)");
    }
}
