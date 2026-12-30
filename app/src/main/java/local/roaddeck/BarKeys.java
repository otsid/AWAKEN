package local.roaddeck;

import java.util.Locale;
import java.util.function.ToIntFunction;

/** Physical vehicle codes only. Gesture/action preferences belong to CastMapping. */
final class BarKeys {
    static final String PREF="cast.bar.v1.";
    private final int[] codes;
    private final int pulses;
    BarKeys(){this(Ae5Keys.defaults(),0);}
    private BarKeys(int[] codes,int pulses){this.codes=codes.clone();this.pulses=pulses;}
    static String hex(int raw){return String.format(Locale.ROOT,"0x%04X",raw);}
    String label(int i){return hex(codes[i])+(pulse(i+1)?" · 单发":"");}
    boolean pulse(int key){return key>=1&&key<=5&&(pulses&(1<<(key-1)))!=0;}
    int lookup(int raw){
        for(int i=0;i<5;i++)if(codes[i]==raw)return i+1;
        return Ae5Keys.systemKey(raw);
    }
    private static boolean valid(int raw,int index){
        return raw>0&&raw<65535&&(Ae5Keys.systemKey(raw)==0||index==3&&Ae5Keys.systemKey(raw)==4);
    }
    static BarKeys read(ToIntFunction<String> pref){
        int[] codes=new int[5];
        for(int i=0;i<5;i++){
            codes[i]=pref.applyAsInt(PREF+i);
            if(!valid(codes[i],i))return new BarKeys();
            for(int j=0;j<i;j++)if(codes[j]==codes[i])return new BarKeys();
        }
        int pulses=pref.applyAsInt(PREF+"pulse");
        return new BarKeys(codes,pulses>=0&&pulses<32?pulses:0);
    }
    void save(java.util.function.ObjIntConsumer<String> put){
        for(int i=0;i<5;i++)put.accept(PREF+i,codes[i]);
        put.accept(PREF+"pulse",pulses);
    }
    // In-memory draft. Never enable pulse conversion based on a lost release alone.
    static final class Learn {
        private final int[] codes=new int[5];
        private int count,released;
        private String hint="";
        synchronized void accept(int raw,int type){
            if(type==0){
                for(int i=0;i<count;i++)if(codes[i]==raw)released|=1<<i;
                return;
            }
            boolean back=type==4&&raw==0x0414&&count==3;
            if(count==5||!back&&type!=1&&type!=2)return;
            for(int i=0;i<count;i++)if(codes[i]==raw){
                hint="已记录 "+CastKeys.BUTTONS[i]+"，请换键";return;
            }
            if(!valid(raw,count)){hint="保留键码，未记录";return;}
            if(back)released|=1<<count;
            codes[count++]=raw;hint="";
        }
        synchronized String prompt(){
            if(count==5)return "已学习 5/5 · 请结束投屏，回五键映射确认";
            return "学习 "+(count+1)+"/5 · 请短按 "+CastKeys.BUTTONS[count]+(hint.isEmpty()?"":" · "+hint);
        }
        synchronized int size(){return count;}
        synchronized int missing(){return ((1<<count)-1)&~released;}
        synchronized String row(int i){
            return i>=count?"待学习":hex(codes[i])+((released&(1<<i))==0?" · 未见松开":" · 已松开");
        }
        synchronized BarKeys result(int pulses){
            if(count!=5||(pulses&~missing())!=0)throw new IllegalStateException("unfinished learning");
            return new BarKeys(codes,pulses);
        }
    }
}
