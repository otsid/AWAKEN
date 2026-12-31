package local.roaddeck;

import java.net.InetAddress;
import java.util.List;

/** Diagnostic state contains no peer identifiers. The caller serializes updates. */
final class PxcDiagnostics {
    static final class Result {
        final int port;
        final boolean matched;
        final String reason;

        private Result(int port,boolean matched,String reason){
            this.port=port;this.matched=matched;this.reason=reason;
        }
        static Result fallback(String reason){
            return new Result(PxcWire.ANNOUNCE,false,reason);
        }
        String describe(){
            return reason+" · "+(matched?"采用公告端口 ":"使用默认端口 ")+port;
        }
    }

    // Resolution callbacks can arrive out of order. Keep the first valid match.
    static final class Lookup {
        private boolean found,wrongNetwork,wrongPeer,wrongPort,failed;
        private Result match;

        void unavailable(){failed=true;}
        boolean found(boolean sameNetwork){
            found=true;
            if(!sameNetwork)wrongNetwork=true;
            return sameNetwork;
        }
        boolean resolved(InetAddress peer,List<InetAddress> addresses,int port){
            if(match!=null)return true;
            found=true;
            for(InetAddress address:addresses){
                if(PxcWire.advertised(peer,address,port)){
                    match=new Result(port,true,"已匹配指定车机的 EasyConn 公告");
                    return true;
                }
                if(address==null)continue;
                if(address.equals(peer))wrongPort=true;
                else wrongPeer=true;
            }
            return false;
        }
        Result result(){
            if(match!=null)return match;
            if(wrongPort)return Result.fallback("已收到公告，目标端口不在允许范围");
            if(wrongPeer)return Result.fallback("已收到公告，设备地址不匹配");
            if(wrongNetwork)return Result.fallback("已收到公告，网络不匹配");
            if(found)return Result.fallback("已收到公告，未能及时解析有效地址");
            if(failed)return Result.fallback("系统服务发现不可用");
            return Result.fallback("1.5 秒内未收到 EasyConn 公告");
        }
    }

    enum Event { NETWORK, USB, DISCOVERING, ACCEPTED, NEGOTIATED, VIDEO, REPLACED, REQUESTED, SENT }
    private int attempt;
    private String network,discovery,negotiation,video,frame;

    // Keep the report header independent of the bounded timeline. Only fixed
    // local labels, numeric video parameters and counts belong in this block.
    private String source="",request="",sourceSize="",media="",encoding="",previous="",keySent="";
    private boolean paused,trimmed;
    private PxcWire.Profile active;
    private final StringBuilder lines=new StringBuilder();
    private static final int LIMIT=8192;
    private long start=-1,last,bytes,work,frames,decodedAtStart,updates,total;
    private String rates="",detail="";
    // One reusable sample on the encoder thread. Times are monotonic nanoseconds.
    static final class Timing {
        long beforePull,pulled,started,submitted,encoded,finished;
        int limit;
    }
    private long pullWait,pacing,draw,encode,send,measured;
    private int limit;
    private volatile String notice="";
    String notice(){return notice;}

    void request(String name,PxcWire.Output output){
        source=name;request=output.fps==0?"":output.label();
    }
    void input(int w,int h,int fps){
        sourceSize="  "+w+"×"+h+" · "+fps+" fps";
    }
    void media(PxcWire.Profile p){media=p.label();}
    void encoder(PxcWire.Profile p){
        remember();
        active=p;
        encoding=p.label();
        clearWindow();
    }
    private void remember(){
        if(active==null||start<0||paused)return;
        finish();
        previous="上次出帧  "+encoding+(rates.isEmpty()?"":" · "+rates+detail);
    }
    private void clearWindow(){
        start=-1;rates=detail="";
        notice=active==null?"":paused?"车联画面暂停更新":active.width+"×"+active.height+" · 等待统计";
    }
    void pause(boolean waiting){
        remember();paused=waiting;
        clearWindow();
    }
    void sentKey(String label){keySent=" · "+label;}
    // The first successful send is the time origin. Count intervals after
    // it so waiting for the first pull does not dilute the measured speed.
    boolean sent(long now,int length,long cost,long decoded){
        return sent(now,length,cost,decoded,null);
    }
    boolean sent(long now,int length,long cost,long decoded,Timing t){
        if(active==null)return false;
        total++;
        if(!paused)previous="";
        if(start<0||now<last){
            start=last=now;bytes=work=frames=updates=0;decodedAtStart=decoded;
            pullWait=pacing=draw=encode=send=measured=0;
            return false;
        }
        last=now;bytes+=length;work+=cost;frames++;
        if(t!=null&&t.beforePull<=t.pulled&&t.pulled<=t.started&&t.started<=t.submitted
                &&t.submitted<=t.encoded&&t.encoded<=t.finished){
            pullWait+=t.pulled-t.beforePull;pacing+=t.started-t.pulled;
            draw+=t.submitted-t.started;encode+=t.encoded-t.submitted;send+=t.finished-t.encoded;
            limit=t.limit;measured++;
        }
        updates=decoded<0?-1:Math.max(0,decoded-decodedAtStart);
        if(now-start<5000)return false;
        publish();
        start=now;bytes=work=frames=0;decodedAtStart=decoded;
        pullWait=pacing=draw=encode=send=measured=0;
        return true;
    }
    private void publish(){
        long ms=last-start;
        String speed=String.format(java.util.Locale.ROOT,"%.1f fps · %.2f Mbps",
            frames*1000.0/ms,bytes*.008/ms);
        rates="手机发送  "+speed+" · 平均处理 "+Math.round(work/(double)frames)+" ms";
        detail=updates<0?"":String.format(java.util.Locale.ROOT,"\n车联画面更新  %.1f fps",updates*1000.0/ms);
        if(measured>0){
            double divisor=measured*1000000d;
            detail+=String.format(java.util.Locale.ROOT,
                "\n当前上限 %d fps · 每帧平均 (ms)  等待拉帧 %.1f · 节流 %.1f · 采集绘制 %.1f · 编码等待 %.1f · 发送 %.1f",
                limit,pullWait/divisor,pacing/divisor,draw/divisor,encode/divisor,send/divisor);
        }
        notice=paused?"车联画面暂停更新":active.width+"×"+active.height+" · "+speed;
    }
    String interval(){return paused?"":rates;}
    void finish(){
        // Preserve a full sample only when the tail is too short to measure.
        if(start>=0&&frames>0&&last-start>=1000)publish();
    }
    void append(long elapsed,String message){
        lines.append('\n').append(elapsed).append(" ms  ").append(message,0,Math.min(512,message.length()));
        if(lines.length()>LIMIT){
            int cut=lines.indexOf("\n",lines.length()-LIMIT+256);
            lines.delete(0,cut<0?lines.length():cut);
            trimmed=true;
        }
    }
    String report(String keys,String end){
        StringBuilder s=new StringBuilder();
        if(!source.isEmpty())s.append("画面  ").append(source).append(sourceSize).append('\n');
        if(!request.isEmpty())s.append("请求  ").append(request).append('\n');
        if(!media.isEmpty())s.append("协商  ").append(media).append('\n');
        if(!encoding.isEmpty()&&!encoding.equals(media))s.append("编码  ").append(encoding).append('\n');
        if(!rates.isEmpty()&&!paused)s.append(rates).append(detail).append('\n');
        else if(start>=0&&!paused)s.append("手机发送  采样时间不足\n");
        if(paused)s.append("车联画面暂停更新 · 五键已暂停\n");
        if(!previous.isEmpty())s.append(previous).append('\n');
        if(total>0)s.append("累计发送  ").append(total).append(" 帧\n");
        if(!keys.isEmpty())s.append("五键  ").append(keys).append(keySent).append('\n');
        if(!end.isEmpty())s.append("结束原因  ").append(end).append('\n');
        return s.append(summary()).append(trimmed?"\n\n时间线（仅保留最近记录）":"\n\n时间线").append(lines).toString();
    }

    PxcDiagnostics(){begin();}
    void begin(){
        remember();
        media=encoding="";active=null;clearWindow();
        attempt++;
        network="未确认";discovery="未检查";negotiation="未完成";
        video="未回连";frame="未收到请求";
    }
    void discovery(Result result){discovery=result.describe();}
    void fallbackPort(int port){discovery+=" · 实际接通 "+port;}
    void mark(Event event){
        switch(event){
            case NETWORK:network="已核对本机网络";break;
            case USB:network="USB 台架";break;
            case DISCOVERING:discovery="等待 EasyConn 公告";break;
            case ACCEPTED:negotiation="通告通过，协商未完成";break;
            case NEGOTIATED:negotiation="已完成";break;
            case VIDEO:video="已回连";break;
            case REPLACED:remember();clearWindow();video="已替换";frame="未收到请求";break;
            case REQUESTED:frame="已请求，尚未发送";break;
            case SENT:frame="手机已发送，出图待确认";break;
        }
    }
    String summary(){
        return "第 "+attempt+" 次连接 · 组网 "+network+"\n服务公告 "+discovery+
            "\n投屏协商 "+negotiation+"\n视频通道 "+video+" · 首帧 "+frame;
    }
}
