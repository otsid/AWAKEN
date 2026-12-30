package local.roaddeck;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** AE5 bench control frames inside an already approved RoadDeck stream. One reader per session. */
final class Ae5Keys {
    // Arrows match the static table. SET and star are aliases, BACK is a PXC reference.
    private static final int[] CODES={0x1050,0x1051,0x1070,0x0414,0x1030};
    private static final int COMMAND=0x10350,HEADER=16,MAX_BODY=4096;
    // Accept only the two integer fields of the bench fixture, in either order.
    private static final String FIELD="\"(code|type)\"\\s*+:\\s*+(0|[1-9][0-9]{0,4})";
    private static final Pattern BODY=Pattern.compile("\\s*+\\{\\s*+"+FIELD+"\\s*+,\\s*+"+FIELD+
        "\\s*+\\}\\s*+\\x00*+");
    static final int HOME=7; // Internal only. Never accepted as a USB simulator byte.
    static final int INTERRUPT=8; // Drop an incomplete press without clearing menu focus.
    private int held;
    private boolean legacyHeld;

    static int[] defaults(){return CODES.clone();}
    static String label(int index){
        return String.format(Locale.ROOT,"0x%04X",CODES[index]);
    }
    static int button(int raw){
        for(int i=0;i<CODES.length;i++)if(CODES[i]==raw)return i+1;
        return 0;
    }

    // Existing one-byte states never start with 0x50, the first byte of the LE command.
    // End the session on mismatched edges instead of converting a missing release into a click.
    int read(DataInputStream in,boolean desktop)throws IOException{
        int first=in.read();
        if(first<0)return -1;
        if(first!=(COMMAND&255)){
            if(first==6&&desktop){held=0;legacyHeld=false;return 6;}
            if(first>5||held!=0)throw new IOException("invalid key state");
            legacyHeld=first!=0;
            return first;
        }
        int command=first|(in.readUnsignedByte()<<8)|(in.readUnsignedByte()<<16)|(in.readUnsignedByte()<<24);
        int size=Integer.reverseBytes(in.readInt());
        int tag=Integer.reverseBytes(in.readInt());
        in.readInt(); // Reserved control field.
        if(legacyHeld||command!=COMMAND||size<=HEADER||size>HEADER+MAX_BODY||tag!=(command^size))
            throw new IOException("invalid AE5 key header");
        byte[] body=new byte[size-HEADER];
        in.readFully(body);
        return event(body);
    }
    static int systemKey(int raw){
        if(raw==0x0412)return HOME;
        if(raw==0x0414||raw==0x1020||raw==0x2012)return 4;
        return 0;
    }
    // Both approved vehicle paths send edges independently of video requests.
    static final class PanelInput {
        private static final class Edge {
            final int key;final long at;
            Edge(int key,long at){this.key=key;this.at=at;}
        }
        private final java.util.ArrayDeque<Edge> edges=new java.util.ArrayDeque<>();
        private final BarKeys codes;
        private final BarKeys.Learn learn;
        private final boolean feedback;
        private final long[] seen=new long[HOME+1];
        private final boolean[] system=new boolean[HOME+1],known=new boolean[HOME+1];
        private int down,current;
        private long last,sampleAt;
        private final long[] cancelledUntil=new long[HOME+1];
        private static final int ECHO_MS=550;
        private boolean pendingBack;
        private long backDeadline;
        private static final long MAX_DELAY_MS=1500;
        private long lastPoll,queuedAt;
        private boolean polled,validSample;
        private int packets,starts,releases,unknown,mapped,dropped,expiredPackets,lastRaw=-1,lastType=-1,lastSlot=-1;
        private String eventText="等待车把按键",actionText="";
        PanelInput(){this(new BarKeys(),null,false);}
        PanelInput(BarKeys codes,BarKeys.Learn learn,boolean feedback){
            this.codes=codes;this.learn=learn;this.feedback=feedback;
        }
        boolean learning(){return learn!=null;}
        synchronized void resolved(int slot,int action){
            mapped++;lastSlot=slot;
            actionText=CastKeys.title(slot)+" → "+CastKeys.ACTIONS[action];
        }
        synchronized String feedback(){
            if(learn!=null)return (pendingBack?"核对 BACK · 请稍候，暂勿按星键":learn.prompt())+"\n"+eventText;
            if(!feedback)return null;
            return eventText+"\n"+(actionText.isEmpty()?"等待映射":"上次映射 · "+actionText);
        }
        // Local counters and mapped action only. Do not include raw input or device data.
        synchronized String receipt(){
            String base="收到 "+packets+" 条"+(unknown==0?"":" · 未识别 "+unknown+" 条");
            if(learn!=null)return base+" · 学习中，未执行";
            return lastSlot<0?base:base+" · 最近映射 "+actionText;
        }
        synchronized String summary(){
            if(packets==0&&expiredPackets>0)return "收到的按键信号已过期或时间异常，已取消 "+expiredPackets+" 条。";
            if(packets==0)return "未收到按键。仅本机预览不会转发车把按键，请确认已投放到车机。";
            String info="收到 "+packets+" 条 · 按下 "+starts+" · 松开 "+releases+" · 未识别 "+unknown+" · 映射 "+mapped+" 次";
            if(lastRaw>=0)info+=String.format(Locale.ROOT,"\n最近键码 0x%04X · type=%d",lastRaw,lastType);
            if(lastSlot>=0)info+="\n最近映射 "+actionText;
            if(dropped>0)info+="\n切页、弹窗或超时丢弃 "+dropped+" 条待处理信号";
            if(expiredPackets>0)info+="\n转发过期或时间异常 "+expiredPackets+" 条";
            if(learn!=null)info+="\n学习模式 · 已拦截动作";
            return info;
        }
        private void edge(int key,long now){edges.add(new Edge(key,now));}
        private boolean recent(int key,long now){return known[key]&&now-seen[key]<=ECHO_MS;}
        private void mark(int key,long now,boolean instant){
            known[key]=true;seen[key]=now;system[key]=instant;
        }
        private void interrupt(long now){
            if(down==0)return;
            cancelledUntil[down]=now+CastKeys.LONG;down=0;
            edge(INTERRUPT,now);edge(0,now);
        }
        // Media BACK can arrive before the matching control code. Keep slot four
        // open for that code before prompting for the fifth physical button.
        private void finishBack(long now){
            if(pendingBack&&now>backDeadline){
                pendingBack=false;
                learn.accept(0x0414,4);
            }
        }
        private void capture(int raw,int type,long now){
            finishBack(now);
            if(type==4&&raw==0x0414&&learn.size()==3){
                if(!pendingBack){pendingBack=true;backDeadline=now+ECHO_MS;}
            }else{
                // A quick tap of the existing star after a media-only BACK should not
                // silently replace BACK with the star. Ask for it again after the prompt.
                if(pendingBack&&codes.lookup(raw)==5)return;
                learn.accept(raw,type);
                if(learn.size()>=4)pendingBack=false;
            }
        }
        // Both processes run on the same phone and use elapsedRealtime.
        // A stale release must cancel the press, never turn it into a hold.
        synchronized void panelEvent(int raw,int type,long at,long now){
            if(type==6){reset(now);return;}
            if(at<0||at>now||now-at>MAX_DELAY_MS){
                expiredPackets++;
                reset(now);
                return;
            }
            event(raw,type,at);
        }
        synchronized void event(int raw,int type,long now){
            if(type==6){reset(now);return;}
            if(raw<0||raw>65535||type<0||type>2&&type!=4)return;
            if(type==4&&raw!=0x0412&&raw!=0x0414)return;
            packets++;
            int key=codes.lookup(raw);
            // A new down after a quiet interval is ambiguous. Start over instead of
            // extending an old lost release into a destructive long BACK.
            boolean continuous=key!=0&&key==down&&now-last<=CastKeys.LONG;
            if(lastRaw<0||raw!=lastRaw||!continuous&&type!=0){lastRaw=raw;lastType=type;}
            if(feedback||learn!=null){
                String kind=type==0?"松开":type==4?"系统键":continuous?"持续":"按下";
                String types=type==0&&lastRaw==raw&&(lastType==1||lastType==2)?
                    lastType+" → 0":Integer.toString(type);
                eventText=BarKeys.hex(raw)+" · type="+types+" · "+kind;
                if(key==0&&learn==null)eventText+=" · 未识别";
            }
            if(learn!=null){
                capture(raw,type,now);
                if(type==0||type==4)releases++;
                if(type!=0)starts++;
                return;
            }
            if(key==0){unknown++;return;}
            if(edges.size()>=24){reset(now);return;}
            expire(now);
            // Cancellation tracks held control keys only. A media pulse is a
            // complete action with its own echo filter, including after reconnect.
            if(type!=4&&cancelledUntil[key]!=0){
                if(type!=0&&now<=cancelledUntil[key]){
                    cancelledUntil[key]=now+CastKeys.LONG;
                    if(feedback)eventText+=" · 已取消的按压";
                    return;
                }
                cancelledUntil[key]=0;
            }
            if(type==4){
                if(down==key||recent(key,now)){
                    if(feedback)eventText+=" · 重复上报";
                    return;
                }
                interrupt(now);
                mark(key,now,true);starts++;releases++;edge(key,now);edge(0,now);return;
            }
            if(type==0){
                if(down==key){down=0;releases++;mark(key,now,false);edge(0,now);}
                return;
            }
            if(continuous){last=now;return;}
            if(system[key]&&recent(key,now)){
                // Keep suppressing the same system-key echo while repeats arrive.
                if(feedback)eventText+=" · 重复上报";
                mark(key,now,true);return;
            }
            boolean repeat=codes.pulse(key)&&known[key]&&now-seen[key]<350;
            mark(key,now,false);
            if(repeat){if(feedback)eventText+=" · 单发去重";return;}
            interrupt(now);
            cancelledUntil[key]=0;
            if(codes.pulse(key)){
                starts++;edge(key,now);edge(0,now);return;
            }
            down=key;last=now;starts++;edge(key,now);
        }
        synchronized void reset(){reset(System.nanoTime()/1000000L);}
        private void clear(long now){
            if(down!=0)cancelledUntil[down]=now+CastKeys.LONG;
            edges.clear();down=current=0;
            polled=validSample=false;
        }
        // The UI has already reset its gesture. Do not consume the next fresh down
        // waiting for a release from a different page or a dismissed dialog.
        synchronized void pageChanged(){
            dropped+=edges.size();
            clear(last);
        }
        private void reset(long now){
            pendingBack=false;
            clear(now);java.util.Arrays.fill(known,false);
            edge(6,now);edge(0,now);
        }
        private void expire(long now){
            if(down!=0&&now-last>3000){cancelledUntil[down]=0;down=0;reset(now);}
        }
        synchronized int sample(long now){
            finishBack(now);
            expire(now);
            boolean stalled=polled&&now-lastPoll>MAX_DELAY_MS;
            lastPoll=now;polled=validSample=true;
            queuedAt=System.nanoTime();
            while(!edges.isEmpty()&&edges.peek().key!=6&&now-edges.peek().at>MAX_DELAY_MS){
                edges.remove();dropped++;stalled=true;
            }
            if(stalled&&(edges.isEmpty()||edges.peek().key!=6)){
                current=0;sampleAt=now;
                if(!edges.isEmpty()&&edges.peek().key!=0)edges.addFirst(new Edge(0,now));
                return INTERRUPT;
            }
            if(!edges.isEmpty()){
                Edge next=edges.remove();current=next.key;sampleAt=next.at;
            }else{
                // Elapsed video frames cannot prove a hold. Only repeats or release advance it.
                sampleAt=current==0?now:last;
            }
            int result=current;
            if(current>=6)current=0;
            return result;
        }
        synchronized long time(){return sampleAt;}
        // One frame in flight per stream. A stop or page change can arrive
        // between the encoder taking a sample and the UI thread consuming it.
        synchronized int deliver(int code){
            if(code<0)return code;
            boolean fresh=validSample&&System.nanoTime()-queuedAt<=MAX_DELAY_MS*1000000L;
            validSample=false;
            if(fresh)return code;
            if(code>0&&code!=6&&code!=INTERRUPT)dropped++;
            return INTERRUPT;
        }
    }
    static int mediaKey(byte[] body){
        if(body.length<10||body[0]!=4||body[1]!=0)return 0;
        return systemKey((body[8]&255)|((body[9]&255)<<8));
    }
    static int[] decode(byte[] body)throws IOException{
        if(body.length>MAX_BODY)throw new IOException("key size");
        Matcher fields=BODY.matcher(new String(body,StandardCharsets.US_ASCII));
        if(!fields.matches()||fields.group(1).equals(fields.group(3)))
            throw new IOException("invalid AE5 key fields");
        boolean codeFirst="code".equals(fields.group(1));
        int raw=Integer.parseInt(fields.group(codeFirst?2:4));
        int type=Integer.parseInt(fields.group(codeFirst?4:2));
        if(type>2||raw>65535)throw new IOException("invalid AE5 key range");
        return new int[]{raw,type};
    }
    private int event(byte[] body)throws IOException{
        int[] pair=decode(body);
        int raw=pair[0],type=pair[1],key=button(raw);
        if(key==0||type>2||(held!=0&&key!=held)||(held==0&&type!=1))
            throw new IOException("unexpected AE5 key event");
        held=type==0?0:key;
        return held;
    }
}
