package local.roaddeck;

import java.time.LocalDate;
import java.util.Locale;

/** Pure display and refresh rules. The device's time zone need not be the forecast's. */
final class WeatherPolicy {
    static final long INTERVAL=30*60_000L;
    static boolean fresh(long now,long saved){
        return saved>0&&now>=saved&&now-saved<INTERVAL;
    }
    static long cacheRemaining(long now,long live,long forecast,String area,String forecastArea){
        if(!fresh(now,live)||!fresh(now,forecast)||area.isEmpty()||!area.equals(forecastArea))return 0;
        return INTERVAL-(now-Math.min(live,forecast));
    }
    // Preserve a failed request's cooldown across foreground transitions.
    static long resumeAt(long elapsed,long next,boolean failed){
        return failed&&elapsed<next?next:0;
    }
    static double coarse(double value){return Math.round(value*100)/100d;}
    static String clean(String s){
        return s==null||"null".equalsIgnoreCase(s.trim())?"":s.trim();
    }
    static String temp(String value){
        try{
            float t=Float.parseFloat(clean(value));
            if(t>=-100&&t<=70)return Math.round(t)+"°";
        }catch(NumberFormatException ignored){}
        return "—";
    }
    static String wind(String direction,String strength){
        String d=clean(direction),s=clean(strength);
        if(!d.isEmpty()&&!d.contains("风"))d+="风";
        if(!s.isEmpty()&&!s.endsWith("级"))s+="级";
        return (d+" "+s).trim();
    }
    static String hint(String sky,String degrees,String power){
        StringBuilder b=new StringBuilder();
        if(sky.contains("雷"))b.append("雷雨注意避险");
        else if(sky.contains("雪")||sky.contains("冻"))b.append("注意路面结冰");
        else if(sky.contains("雨"))b.append("雨天路滑");
        else if(sky.contains("雾")||sky.contains("沙"))b.append("注意能见度");
        String wind=clean(power);
        if(!wind.contains("≤")&&!wind.contains("<")&&!wind.contains("以下")){
            String[] levels=wind.split("[^0-9]+");
            for(String level:levels)if(level.length()>0&&level.length()<=2&&Integer.parseInt(level)>=6){
                if(b.length()>0)b.append(" · ");
                b.append("留意强风");break;
            }
        }
        try{
            float t=Float.parseFloat(degrees);
            if(t>=35&&t<=70){
                if(b.length()>0)b.append(" · ");
                b.append("高温防暑");
            }
        }catch(NumberFormatException ignored){}
        return b.toString();
    }
    static int day(String date,LocalDate today){
        try{
            long delta=LocalDate.parse(date).toEpochDay()-today.toEpochDay();
            if(delta>=1&&delta<=3)return (int)delta;
        }catch(java.time.DateTimeException ignored){}
        return -1;
    }
    static String label(LocalDate date,int day){
        return (day==1?"明天":day==2?"后天":"周"+"一二三四五六日".charAt(date.getDayOfWeek().getValue()-1))
            +String.format(Locale.CHINA,"  %d/%d",date.getMonthValue(),date.getDayOfMonth());
    }
    // Shared space for weather, date, and the always accessible GPS control.
    static int barWidth(int available){
        return available>=218?82:available>=179?76:available>=135?55:available>=94?32:Math.max(0,available-58);
    }
}
