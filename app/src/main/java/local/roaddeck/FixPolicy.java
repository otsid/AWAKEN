package local.roaddeck;

/** Pure policy. Monotonic timestamps only. A cached fix is never a live velocity. */
final class FixPolicy {
    static final int GPS=0, FUSED=1, NETWORK=2, AMAP=3;
    static final long SPEED_MS=5000, PRECISE_MS=15000, ROUGH_MS=30000, CACHE_MS=120000;
    static final class Sample {
        final int source;
        final long time;
        final float accuracy;
        final boolean cached;
        final boolean gnss;
        Sample(int source,long time,float accuracy,boolean cached){
            this(source,time,accuracy,cached,source==GPS);
        }
        Sample(int source,long time,float accuracy,boolean cached,boolean gnss){
            this.source=source;this.time=time;this.accuracy=accuracy;this.cached=cached;this.gnss=gnss;
        }
        boolean usable(long now){
            return source>=GPS&&source<=AMAP&&time>0&&time<=now&&now-time<=CACHE_MS
                    &&accuracy>0&&accuracy<=1000;
        }
        boolean precise(long now){
            boolean liveGnss=!cached&&gnss&&(source==GPS||source==AMAP);
            return usable(now)&&liveGnss&&accuracy<=30&&now-time<=PRECISE_MS;
        }
        boolean speed(long now,boolean present,float mps){
            return precise(now)&&present&&now-time<=SPEED_MS&&mps>=0&&mps<100;
        }
        boolean lastKnown(long now){
            return cached||now-time>(gnss?PRECISE_MS:ROUGH_MS);
        }
        private double score(long now){
            if(!usable(now))return Double.POSITIVE_INFINITY;
            if(precise(now))return -1000;
            // Recent fixes beat cached locations; poor GPS cannot mask a more accurate network fix.
            return (lastKnown(now)?3000:0)+accuracy+((now-time)*.003);
        }
    }
    static boolean prefer(Sample candidate,Sample previous,long now){
        if(candidate==null||!candidate.usable(now))return false;
        if(previous==null||!previous.usable(now))return true;
        double p=candidate.score(now),q=previous.score(now);
        return p<q || p==q&&candidate.time>previous.time;
    }
    static boolean replaces(Sample candidate,Sample old,long now){
        if(!candidate.usable(now))return false;
        if(old==null||!old.usable(now))return true;
        if(candidate.time<old.time)return false;
        if(candidate.cached&&!old.cached&&candidate.time==old.time)return false;
        if(!candidate.cached&&old.cached)return true;
        if(old.precise(now)&&!candidate.precise(now))return false;
        if(now-old.time<5000&&candidate.accuracy>old.accuracy*3&&!candidate.precise(now))return false;
        return candidate.time>old.time||candidate.accuracy<old.accuracy;
    }
    // Only the explicit nationwide action may submit an unbounded POI request.
    static final int LOCAL_RADIUS=30000, SHORTCUT_RADIUS=5000;
    static boolean validCenter(double lat,double lon){
        return lat>=-90&&lat<=90&&lon>=-180&&lon<=180&&(lat!=0||lon!=0);
    }
    static double distanceMeters(double lat,double lon,double toLat,double toLon){
        if(!validCenter(lat,lon)||!validCenter(toLat,toLon))return Double.POSITIVE_INFINITY;
        double a=Math.sin(Math.toRadians(toLat-lat)/2),b=Math.sin(Math.toRadians(toLon-lon)/2);
        double h=a*a+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(toLat))*b*b;
        return 12742000.0*Math.asin(Math.sqrt(Math.min(1,h)));
    }
    static String distanceLabel(double meters){
        return meters<1000?Math.round(meters)+" 米":String.format(java.util.Locale.CHINA,"%.1f 公里",meters/1000);
    }
    private FixPolicy(){}
}
