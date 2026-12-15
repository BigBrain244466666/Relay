package com.relaymusic.player;
final class VisualPacing {
    private int fps=60,slow,good;private long last;
    int fps(int mode){return mode==1?60:mode==2?45:mode==3?30:fps;}
    boolean due(long now,int mode){long interval=1_000_000_000L/fps(mode);if(last!=0&&now-last<interval-2_000_000L)return false;last=last==0||now-last>interval*2?now:last+interval;return true;}
    void sample(long workNs,long gapNs){boolean late=workNs>12_000_000L||(gapNs>0&&gapNs>1_000_000_000L/fps*1.65);if(late){slow++;good=0;}else{good++;slow=Math.max(0,slow-1);}if(slow>=8&&fps>30){fps=fps==60?45:30;slow=good=0;}if(good>=240&&fps<60){fps=fps==30?45:60;slow=good=0;}}
    void reset(){last=0;slow=good=0;}
}
