package local.roaddeck;

import java.util.Arrays;
import java.util.Locale;

/** One local trip, one confirmed battery. No GPS interpolation across missing BLE samples. */
final class RideEnergy {
    static final int LIMIT=120;
    private AntStatus previous;
    private double lastDistance;
    private double netWh,returnedWh,metres,peakA=-1,peakW=-1;
    private int spread=-1;
    private boolean estimated,signed;
    private final int[] trace=new int[LIMIT];
    private int count,stride=1,partial;
    private void compact(){
        // Merge adjacent peaks within a continuous stretch. Keep gaps as separators.
        int out=0;
        for(int i=0;i<count;){
            int peak=trace[i++];
            if(peak>=0&&i<count&&trace[i]>=0)peak=Math.max(peak,trace[i++]);
            trace[out++]=peak;
        }
        if(out<=LIMIT*3/4){
            if(stride<=Integer.MAX_VALUE/2)stride*=2;
        }else{
            // Many very short stretches. Coarsen the oldest half, retaining its
            // peak and any interruption in each group, without inflating stride.
            int n=0;
            for(int i=0;i<LIMIT/2;i+=4){
                int peak=-1;
                boolean gap=false;
                for(int k=i;k<i+4;k++){
                    peak=Math.max(peak,trace[k]);
                    gap|=trace[k]<0;
                }
                if(peak>=0)trace[n++]=peak;
                if(gap)trace[n++]=-1;
            }
            System.arraycopy(trace,LIMIT/2,trace,n,out-LIMIT/2);
            out=n+out-LIMIT/2;
        }
        count=out;
    }
    private void append(int watts){
        // Keep the in-progress peak visible to live views, drafts and the final report.
        if(watts<0){
            partial=0;
            if(count>0&&trace[count-1]<0)return;
        }else if(partial>0){
            trace[count-1]=Math.max(trace[count-1],watts);
            if(++partial==stride)partial=0;
            return;
        }
        if(count==LIMIT)compact();
        trace[count++]=watts;
        if(watts>=0&&stride>1)partial=1;
    }
    void gap(){
        if(previous!=null)append(-1);
        previous=null;
    }
    void observe(AntStatus s,double distance,boolean moving){
        if(s==null||s.cloud||!moving||!Double.isFinite(distance)||distance<0){gap();return;}
        AntStatus old=previous;
        if(old!=null&&s.time<=old.time)return;
        double delta=distance-lastDistance;
        previous=s;lastDistance=distance;
        if(Double.isFinite(s.displayAmps))peakA=Math.max(peakA,Math.abs(s.displayAmps));
        int power=Double.isFinite(s.displayWatts)?(int)Math.round(Math.abs(s.displayWatts)):-1;
        peakW=Math.max(peakW,power);spread=Math.max(spread,s.spreadMv);
        long ms=old==null?0:s.time-old.time;
        if(ms>=AntStatus.TTL)append(-1);
        append(power);
        if(ms<=0||ms>=AntStatus.TTL||delta<0||delta>ms*.1+60)return;
        if(Double.isFinite(old.watts)&&Double.isFinite(s.watts)){
            // Integrate each side of a zero crossing separately.
            double hours=ms/3600000d;
            double x=old.watts,y=s.watts;
            netWh+=(x+y)*.5*hours;
            double min=Math.min(x,y),max=Math.max(x,y);
            if(max<=0)returnedWh-=(x+y)*.5*hours;
            else if(min<0)returnedWh+=.5*hours*min*min/(max-min);
            signed=true;
        }else{
            // Some ANT variants report power magnitude only. Use a separate
            // capacity counter; never infer current direction from speed or magnitude.
            if(old.pack==null||s.pack==null||old.pack.totalAh!=s.pack.totalAh)return;
            double ah=old.pack.leftAh-s.pack.leftAh;
            if(!Double.isFinite(ah)||Math.abs(ah)>.002+1000*ms/3600000d)return;
            netWh+=ah*(old.volts+s.volts)*.5;
            estimated=true;
        }
        metres+=delta;
    }
    Report report(){
        if(count==0)return null;
        return new Report(netWh,signed&&!estimated?returnedWh:-1,metres,peakA,peakW,spread,
            estimated,Arrays.copyOf(trace,count));
    }
    static final class Report {
        final double net,returned,distance,amps,watts;
        final int spread;
        final boolean estimated;
        final int[] curve;
        private Report(double net,double returned,double distance,double amps,double watts,int spread,
                       boolean estimated,int[] curve){
            this.net=net;this.returned=returned;this.distance=distance;this.amps=amps;this.watts=watts;
            this.spread=spread;this.estimated=estimated;this.curve=curve;
        }
        double efficiency(){return distance>=100&&net>0?net*1000/distance:Double.NaN;}
        double range(AntStatus s){
            double rate=efficiency();
            if(s==null||s.pack==null||distance<500||!(rate>=3&&rate<=500))return Double.NaN;
            double km=s.volts*s.pack.leftAh/rate;
            return km<=1500?km:Double.NaN;
        }
        String encode(){
            StringBuilder out=new StringBuilder().append(net).append(',').append(returned).append(',')
                .append(distance).append(',').append(amps).append(',').append(watts).append(',')
                .append(spread).append(',').append(estimated?1:0);
            for(int power:curve)out.append(',').append(power);
            return out.toString();
        }
        static Report decode(String text){
            if(text==null||text.length()>2048)return null;
            String[] v=text.split(",",-1);
            if(v.length<8||v.length>LIMIT+7)return null;
            try{
                double[] values=new double[5];
                for(int i=0;i<5;i++){
                    values[i]=Double.parseDouble(v[i]);
                    if(!Double.isFinite(values[i])||Math.abs(values[i])>1e8||i>0&&values[i]<-1)return null;
                }
                int[] curve=new int[v.length-7];
                for(int i=0;i<curve.length;i++){
                    curve[i]=Integer.parseInt(v[7+i]);
                    if(curve[i]<-1||curve[i]>1000000)return null;
                }
                return new Report(values[0],values[1],values[2],values[3],values[4],
                    Integer.parseInt(v[5]),"1".equals(v[6]),curve);
            }catch(NumberFormatException bad){return null;}
        }
        static String fmt(double value,String unit){
            return Double.isFinite(value)?String.format(Locale.ROOT,"%.1f %s",value,unit):"—";
        }
        String amount(){return distance>0?(estimated?"≈":"")+fmt(net,"Wh"):"—";}
        String recovery(){return returned>=0&&distance>0?fmt(returned,"Wh"):"—";}
        String peak(){return (amps>=0?fmt(amps,"A"):"—")+"  /  "+(watts>=0?fmt(watts/1000,"kW"):"—");}
    }
}
