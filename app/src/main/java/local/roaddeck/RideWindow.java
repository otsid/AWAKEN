package local.roaddeck;

import java.util.Arrays;

/** Monotonic, in-memory ride data. Missing seconds are gaps, never zeroes. */
final class RideWindow {
    private final int[] samples=new int[60];
    private final long[] seconds=new long[60];
    private long start=-1;
    private int peak=-1;
    RideWindow(){reset();}
    void reset(){
        Arrays.fill(seconds,-1);Arrays.fill(samples,-1);start=-1;peak=-1;
    }
    void sample(long now,int kmh){
        if(now<0)return;
        long sec=now/1000;
        int slot=(int)(sec%60);
        seconds[slot]=sec;
        samples[slot]=kmh>=0&&kmh<360?kmh:-1;
        if(samples[slot]<0)return;
        if(start<0&&kmh>=4)start=now;
        peak=Math.max(peak,kmh);
    }
    int speed(long now,int ago){
        if(now<0||ago<0||ago>=60)return -1;
        long sec=now/1000-ago;
        if(sec<0)return -1;
        int ix=(int)(sec%60);
        return seconds[ix]==sec?samples[ix]:-1;
    }
    int peak(){return peak;}
    long elapsed(long now){return start<0?-1:Math.max(0,(now-start)/1000);}
    static float fraction(int value){return Math.max(0f,Math.min(1f,value/160f));}
}
