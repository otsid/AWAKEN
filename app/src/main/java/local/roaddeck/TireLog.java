package local.roaddeck;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.*;

/** Pressure samples. Only manual measurements enter the local history. */
final class TireLog {
    static final long DAY=86400000L, WEEK=7*DAY, MAX_AGE=30*60000L;
    static final int LIMIT=200;
    static final class Sample {
        final long at;
        final Double front,rear,frontC,rearC;
        Sample(long time,Double f,Double r,Double ft,Double rt){
            if(time<=0||!range(f,0,10)||!range(r,0,10)||!range(ft,-50,150)||!range(rt,-50,150)
                ||f==null&&r==null||f==null&&ft!=null||r==null&&rt!=null)throw new IllegalArgumentException("请检查压力和胎温");
            at=time;front=f;rear=r;frontC=ft;rearC=rt;
        }
        private boolean range(Double v,int lo,int hi){return v==null||Double.isFinite(v)&&v>=lo&&v<=hi;}
        boolean recent(long now){return now>=at&&now-at<MAX_AGE;}
        String age(long now){
            if(now<at)return "时间异常";
            long minutes=(now-at)/60000L;
            return minutes==0?"刚刚":minutes<60?minutes+" 分钟前":minutes<1440?minutes/60+" 小时前":minutes/1440+" 天前";
        }
        String stamp(){return date("MM-dd HH:mm").format(new Date(at));}
        String values(boolean frontWheel){
            Double pressure=frontWheel?front:rear,temp=frontWheel?frontC:rearC;
            return fmt(pressure)+" bar   "+(temp==null?"—":fmt(temp))+" °C";
        }
        String badge(){return "手录  "+fmt(front)+" / "+fmt(rear)+" bar";}
        String encode(){return at+","+raw(front)+","+raw(rear)+","+raw(frontC)+","+raw(rearC);}
    }
    static Sample choose(Sample cloud,Sample manual,long now){
        if(cloud!=null&&cloud.recent(now))return cloud;
        return manual!=null&&manual.recent(now)?manual:null;
    }
    static Sample cloud(long at,Double f,Double r,Double ft,Double rt){
        if(f==null&&r==null)return null;
        return new Sample(at,f,r,f==null?null:ft,r==null?null:rt);
    }
    private static String raw(Double n){return n==null?"":Double.toString(n);}
    static String fmt(Double n){
        if(n==null)return "—";
        String v=String.format(Locale.ROOT,"%.2f",n);
        return v.endsWith("0")?v.substring(0,v.length()-1):v;
    }
    private static SimpleDateFormat date(String pattern){
        SimpleDateFormat f=new SimpleDateFormat(pattern,Locale.ROOT);f.setLenient(false);return f;
    }
    static String timestamp(long now){return date("yyyy-MM-dd HH:mm").format(new Date(now));}
    private static Double number(String input,String field,boolean pressure){
        String v=input==null?"":input.trim().replace(',','.');
        if(v.isEmpty())return null;
        if(!v.matches("-?[0-9]{1,3}([.][0-9]{1,2})?"))throw new IllegalArgumentException(field+"格式不正确");
        double n=Double.parseDouble(v);
        if(pressure?(n<0||n>10):(n< -50||n>150))
            throw new IllegalArgumentException(field+(pressure?"请使用 bar（0–10）":"请使用 °C（-50–150）"));
        return n;
    }
    static Sample parse(String stamp,String f,String r,String ft,String rt,long now){
        String t=stamp.trim();ParsePosition pos=new ParsePosition(0);
        Date when=date("yyyy-MM-dd HH:mm").parse(t,pos);
        if(when==null||pos.getIndex()!=t.length()||!timestamp(when.getTime()).equals(t))
            throw new IllegalArgumentException("时间格式：年-月-日 时:分");
        if(when.getTime()>now||now-when.getTime()>=WEEK)throw new IllegalArgumentException("请填写最近七天内的实际测量时间");
        Double front=number(f,"前轮胎压",true),rear=number(r,"后轮胎压",true);
        Double frontT=number(ft,"前轮胎温",false),rearT=number(rt,"后轮胎温",false);
        if(front==null&&rear==null)throw new IllegalArgumentException("请至少填写一个轮胎的胎压");
        if(front==null&&frontT!=null||rear==null&&rearT!=null)throw new IllegalArgumentException("请补充对应车轮的胎压");
        return new Sample(when.getTime(),front,rear,frontT,rearT);
    }
    private final TreeMap<Long,Sample> rows=new TreeMap<>(Collections.reverseOrder());
    void put(Sample row,long now){
        if(row.at>now||now-row.at>=WEEK)throw new IllegalArgumentException("采样时间无效");
        rows.put(row.at,row);prune(now);
        while(rows.size()>LIMIT)rows.pollLastEntry();
    }
    void remove(long at){rows.remove(at);}
    void clear(){rows.clear();}
    boolean prune(long now){return rows.keySet().removeIf(t->now-t>=WEEK);}
    Sample latest(long now){
        if(rows.isEmpty())return null;
        Sample x=rows.firstEntry().getValue();
        return x.at>now||now-x.at>=WEEK?null:x;
    }
    List<Sample> history(long now,long range){
        List<Sample> out=new ArrayList<>();
        for(Sample x:rows.values())if(now>=x.at&&now-x.at<Math.min(range,WEEK))out.add(x);
        return out;
    }
    String encode(){
        StringBuilder out=new StringBuilder();
        for(Sample row:rows.values())out.append(row.encode()).append(';');
        return out.toString();
    }
    static TireLog load(String value,long now){
        TireLog log=new TireLog();
        if(value==null||value.length()>20000)return log;
        for(String row:value.split(";")){
            String[] v=row.split(",",-1);
            if(v.length!=5)continue;
            try{
                log.put(new Sample(Long.parseLong(v[0]),number(v[1],"",true),number(v[2],"",true),
                    number(v[3],"",false),number(v[4],"",false)),now);
            }catch(IllegalArgumentException invalid){/* ignore invalid local rows */}
        }
        return log;
    }
}
