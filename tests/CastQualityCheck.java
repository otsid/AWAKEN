package local.roaddeck;
import java.io.*;
import java.net.*;
public final class CastQualityCheck {
    public static void main(String[] args){
        for(int fps:new int[]{5,25,30,45,60}){
            assert CastQuality.encoderRate(fps,true,false)==(fps>30?fps*2:0);
            assert CastQuality.encoderRate(fps,true,true)==0;
            assert CastQuality.encoderRate(fps,false,false)==0;
            assert CastSize.patternX(0,fps)==64&&CastSize.patternX(2*fps,fps)==960;
            assert CastSize.patternX(fps,fps)==512&&CastSize.patternX(3*fps,fps)==512;
            for(int n=0;n<4*fps;n++){
                float x=CastSize.patternX(n,fps),next=CastSize.patternX(n+1,fps);
                assert x>=64&&x<=960&&(n<2*fps?next>x:next<x);
                assert x==CastSize.patternX(n+4*fps,fps);
            }
        }
        // A slow (19 s + 19 s) reconnect is healthy at each stage boundary.
        assert CastQuality.responsive(19000,true)&&!CastQuality.responsive(24000,true);
        assert !CastQuality.responsive(10000,false)&&CastQuality.responsive(9999,false);
        assert CastQuality.video(8999,1000,0,900,0)==CastQuality.Video.LIVE;
        assert CastQuality.video(9000,1000,0,900,0)==CastQuality.Video.WAIT;
        assert CastQuality.video(31000,1000,0,900,30000)==CastQuality.Video.WAIT;
        assert CastQuality.video(61000,1000,0,900,60500)==CastQuality.Video.LOST;
        assert CastQuality.video(31000,1000,0,900,0)==CastQuality.Video.LOST;
        assert CastQuality.video(31000,1000,30900,31000,0)==CastQuality.Video.WAIT;
        assert CastQuality.video(31001,31000,0,30950,0)==CastQuality.Video.LIVE;
        assert CastQuality.video(9200,1000,1200,9100,9150)==CastQuality.Video.DECODER_STALLED;
        CastQuality q=new CastQuality(60,6000000,0);
        assert !q.sample(1500,45)&&q.fps()==60;
        assert q.sample(3000,45)&&q.fps()==45&&q.bitrate()==4500000;
        assert !q.sample(4500,45)&&q.sample(6000,45)&&q.fps()==30;
        for(int i=1;i<=8;i++)q.sample(6000+1500L*i,7);
        assert q.fps()==60&&q.bitrate()==6000000;
        // Replay sustained 28/21/16 ms work from a 60 fps session; no 30 fps latch.
        CastQuality priority=new CastQuality(60,6000000,0,true);
        CastQuality adaptive=new CastQuality(60,6000000,0);
        for(int i=1;i<=8;i++){
            int cost=i<=4?28:i<=6?21:16;
            priority.sample(i*1500L,cost);adaptive.sample(i*1500L,cost);
            assert priority.fps()==60;
            if(i==4)assert priority.bitrate()==3000000&&adaptive.fps()==30;
            if(i==6)assert adaptive.fps()==45;
            if(i==8)assert adaptive.fps()==60;
        }
        for(int max:new int[]{25,30,45,60}){
            CastQuality capped=new CastQuality(max,4500000,0,true);
            for(int i=1;i<=8;i++){
                capped.sample(i*1500L,i<=4?45:8);
                assert capped.fps()==max;
            }
            assert capped.bitrate()==4500000;
        }
        assert !CastQuality.refreshMap(32)&&CastQuality.refreshMap(33);
        assert CastQuality.canReuseMap(99)&&!CastQuality.canReuseMap(100)&&!CastQuality.canReuseMap(-1);
        CastQuality.MapRefresh refresh=new CastQuality.MapRefresh();
        long first=refresh.begin(0);
        assert first!=0&&refresh.begin(33)==0;
        assert refresh.timeout(first,100)&&refresh.begin(1099)==0;
        long second=refresh.begin(1100);
        assert second!=0&&second!=first;
        assert !refresh.finish(first)&&!refresh.timeout(first,1110)&&refresh.begin(1111)==0;
        assert refresh.finish(second)&&!refresh.finish(second);
        assert refresh.begin(1133)!=0;
        CastQuality low=new CastQuality(10,250000,0);
        for(int i=1;i<=10;i++)low.sample(1500L*i,200);
        assert low.fps()==10&&low.bitrate()==250000;
        assert PxcWire.transientLoss(new SocketTimeoutException());
        assert PxcWire.transientLoss(new SocketException());
        assert !PxcWire.transientLoss(new EOFException());
        assert !PxcWire.transientLoss(new ConnectException());
        assert !PxcWire.transientLoss(new IOException("invalid frame"));
        assert PxcWire.reconnect(true,true,true,0)&&PxcWire.reconnect(true,true,true,1);
        assert !PxcWire.reconnect(true,true,true,2)&&!PxcWire.reconnect(false,true,true,0);
        assert !PxcWire.reconnect(true,false,true,0)&&!PxcWire.reconnect(true,true,false,0);
        System.out.println("Cast: dynamic test marker, quality ramp, limits, transient loss and reconnect gates passed");
    }
}
