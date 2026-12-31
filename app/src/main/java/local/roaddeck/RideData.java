package local.roaddeck;

import java.util.*;
import java.time.*;
import java.time.format.DateTimeFormatter;

/** Distances are metres, times are Unix milliseconds. Each path can have gaps. */
final class RideData {
    static final String CLOUD="品牌云端",FILE="文件导入",PHONE="本机 GPS";
    static final int MAX_POINTS=1024;
    static final class Point {
        final double lat,lon;
        final boolean start;
        Point(double lat,double lon,boolean start){
            if(!valid(lat,lon))throw new IllegalArgumentException();
            this.lat=lat;this.lon=lon;this.start=start;
        }
    }
    static boolean valid(double lat,double lon){
        return Math.abs(lat)<=90&&Math.abs(lon)<=180&&(lat!=0||lon!=0);
    }
    static final class Path {
        final List<Point> points=new ArrayList<>();
        private Point last;
        private int count,step=1;
        private boolean gap=true;
        double metres;
        void gap(){gap=true;}
        void add(double lat,double lon){
            Point p=new Point(lat,lon,gap);
            if(!gap)metres+=distance(last,p);
            if(points.size()>=MAX_POINTS){
                List<Point> reduced=new ArrayList<>();
                for(int i=0;i<points.size();i+=2){
                    Point a=points.get(i);
                    reduced.add(i>0&&points.get(i-1).start?new Point(a.lat,a.lon,true):a);
                }
                // The final odd point has no retained successor in this batch.
                // Carry its segment boundary forward for drawing only, after measuring.
                if(points.get(points.size()-1).start&&!p.start)p=new Point(lat,lon,true);
                points.clear();points.addAll(reduced);step=Math.min(step*2,1<<20);
            }
            if(p.start||count%step==0)points.add(p);
            count++;gap=false;last=p;
        }
        List<Point> finish(){
            List<Point> path=new ArrayList<>(points);
            if(last!=null&&last!=points.get(points.size()-1))path.add(last);
            return path;
        }
        private static double distance(Point a,Point b){
            double x=Math.sin(Math.toRadians(a.lat-b.lat)*.5),y=Math.sin(Math.toRadians(a.lon-b.lon)*.5);
            double h=x*x+Math.cos(Math.toRadians(a.lat))*Math.cos(Math.toRadians(b.lat))*y*y;
            return 12742000*Math.asin(Math.sqrt(Math.min(1,h)));
        }
    }
    final String source;
    final long start,end;
    final double metres;
    final List<Point> points;
    final RideEnergy.Report energy;
    RideData(String source,long start,long end,double metres,List<Point> points){
        this(source,start,end,metres,points,null);
    }
    RideData(String source,long start,long end,double metres,List<Point> points,RideEnergy.Report energy){
        this.energy=energy;
        if(start<946684800000L||start>System.currentTimeMillis()+300000||end<start||end>System.currentTimeMillis()+300000||
            !(metres>=0&&metres<=10000000)||metres==0&&points.size()<2)throw new IllegalArgumentException();
        this.source=source;this.start=start;this.end=end;this.metres=metres;
        this.points=Collections.unmodifiableList(new ArrayList<>(points));
    }
    static long time(String text){
        if(text==null)return 0;
        String t=text.trim().replace('/','-');
        try{
            if(t.matches("[0-9]{10}"))return Long.parseLong(t)*1000;
            if(t.matches("[0-9]{13}"))return Long.parseLong(t);
            if(t.isEmpty())return 0;
            if(t.matches("[0-9]{14}"))
                return LocalDateTime.parse(t,DateTimeFormatter.ofPattern("uuuuMMddHHmmss",Locale.ROOT)
                        .withResolverStyle(java.time.format.ResolverStyle.STRICT))
                        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            t=t.replace(' ','T');
            try{return Instant.parse(t).toEpochMilli();}
            catch(DateTimeException e){return LocalDateTime.parse(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();}
        }catch(DateTimeException|ArithmeticException bad){return 0;}
    }
    String stamp(){
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm",Locale.ROOT).withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(start));
    }
    static String km(double metres){return String.format(Locale.ROOT,"%.2f km",metres/1000);}
    String duration(){
        long seconds=(end-start)/1000;
        return seconds==0?"时长未知":String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,(seconds/60)%60,seconds%60);
    }
    private boolean same(RideData r){
        if(PHONE.equals(source)&&PHONE.equals(r.source))return start==r.start;
        return start==r.start||Math.abs(start-r.start)<=60000&&Math.abs(end-r.end)<=60000
            &&Math.abs(metres-r.metres)<=Math.max(15,metres*.02);
    }
    static List<RideData> merge(List<RideData> preferred,List<RideData> extra){
        List<RideData> out=new ArrayList<>();
        for(List<RideData> group:Arrays.asList(preferred,extra)){
            next:for(RideData r:group){
                for(int i=0;i<out.size();i++){
                    RideData first=out.get(i);
                    if(first.same(r)){
                        boolean enrich=first.points.size()<2&&r.points.size()>=2;
                        if(enrich||first.energy==null&&r.energy!=null)
                            out.set(i,new RideData(!enrich||first.source.equals(r.source)?first.source:first.source+" · 轨迹来自"+r.source,
                                first.start,first.end,first.metres,enrich?r.points:first.points,first.energy!=null?first.energy:r.energy));
                        continue next;
                    }
                }
                out.add(r);
            }
        }
        out.sort((a,b)->Long.compare(b.start,a.start));
        return out;
    }
    // Only plain cloud records may be evicted. Legacy enriched records contain local points.
    static List<RideData> partition(List<RideData> rides,boolean cloud){
        List<RideData> out=new ArrayList<>();
        for(RideData r:rides)if(CLOUD.equals(r.source)==cloud)out.add(r);
        return out;
    }
    static boolean identical(List<RideData> a,List<RideData> b){
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++){
            RideData x=a.get(i),y=b.get(i);
            if(x==y)continue;
            if(x.energy!=y.energy&&(x.energy==null||y.energy==null||!x.energy.encode().equals(y.energy.encode())))return false;
            if(x.start!=y.start||x.end!=y.end||x.metres!=y.metres||!x.source.equals(y.source)
                    ||x.points.size()!=y.points.size())return false;
            for(int k=0;k<x.points.size();k++){
                Point p=x.points.get(k),q=y.points.get(k);
                if(p.lat!=q.lat||p.lon!=q.lon||p.start!=q.start)return false;
            }
        }
        return true;
    }
    static List<RideData> cache(List<RideData> fresh,List<RideData> old,int limit){
        List<RideData> merged=merge(fresh,old);
        return new ArrayList<>(merged.subList(0,Math.min(limit,merged.size())));
    }
    static double[] totals(List<RideData> list,LocalDate today,ZoneId zone){
        double[] sums=new double[4];
        for(RideData ride:list){
            LocalDate day=Instant.ofEpochMilli(ride.start).atZone(zone).toLocalDate();
            if(day.isAfter(today))continue;
            if(day.equals(today))sums[0]+=ride.metres;
            if(day.isAfter(today.minusDays(7)))sums[1]+=ride.metres;
            if(day.isAfter(today.minusDays(30)))sums[2]+=ride.metres;
            sums[3]+=ride.metres;
        }
        return sums;
    }
}
