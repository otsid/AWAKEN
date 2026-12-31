package local.roaddeck;
import java.time.*;
import java.util.*;
public class RideDataCheck {
    public static void main(String[] args){
        long at=RideData.time("2025-01-10T18:00:00Z");
        assert at==RideData.time("2025-01-11T02:00:00+08:00");
        assert at==RideData.time(String.valueOf(at/1000));
        assert at==RideData.time(String.valueOf(at));
        assert RideData.time("invalid")==0;
        assert RideData.time("20240229090000")==RideData.time("2024-02-29T09:00:00");
        assert RideData.time("20250230090000")==0&&RideData.time("20250229090000")==0;
        assert RideData.time("20250101240000")==0;
        for(int split=RideData.MAX_POINTS-3;split<=RideData.MAX_POINTS+1;split++){
            RideData.Path segments=new RideData.Path();
            for(int i=0;i<8193;i++){
                if(i==split)segments.gap();
                segments.add(i<split?1:2,3+i*.00001);
                if(i==1024||i==8192){
                    List<RideData.Point> line=segments.finish();
                    int breaks=0;
                    for(int j=1;j<line.size();j++){
                        boolean crossing=line.get(j-1).lat!=line.get(j).lat;
                        assert line.get(j).start==crossing;
                        if(crossing)breaks++;
                    }
                    assert breaks==(i>=split?1:0);
                    assert Math.abs(segments.metres-(i-breaks)*1.1115)<i*.001;
                }
            }
        }
        assert !RideData.valid(0,0)&&!RideData.valid(91,20)&&!RideData.valid(35,-181);
        assert !RideData.valid(Double.NaN,30)&&RideData.valid(-1,-3);
        RideData.Path path=new RideData.Path();
        path.add(1,1);path.add(1.001,1);path.gap();path.add(2,2);path.add(2.001,2);
        assert path.metres>221&&path.metres<224&&path.finish().get(2).start;
        RideData local=new RideData(RideData.PHONE,at,at+120000,222,path.finish());
        RideData cloud=new RideData(RideData.CLOUD,at,at+120000,225,Collections.emptyList());
        List<RideData> list=RideData.merge(Arrays.asList(cloud),Arrays.asList(local,local));
        assert list.size()==1&&list.get(0).points.size()==4&&list.get(0).metres==225;
        assert RideData.partition(list,false).size()==1; // enriched legacy entry
        List<RideData> mixed=Arrays.asList(local,new RideData(RideData.CLOUD,at-900000,at-800000,100,Collections.emptyList()));
        List<RideData> fresh=new ArrayList<>();
        for(int i=1;i<=202;i++){
            long t=at+i*200000L;
            fresh.add(new RideData(RideData.CLOUD,t,t+100000,100,Collections.emptyList()));
        }
        List<RideData> keep=RideData.partition(mixed,false);
        List<RideData> cache=RideData.cache(fresh,RideData.partition(mixed,true),200);
        assert cache.size()==200&&keep.size()==1&&keep.get(0)==local;
        assert RideData.merge(cache,keep).size()==201;
        assert RideData.identical(keep,RideData.merge(keep,keep));
        RideData empty=new RideData(RideData.FILE,at,at+120000,222,Collections.emptyList());
        List<RideData> before=Collections.singletonList(empty);
        List<RideData> after=RideData.merge(before,keep);
        assert after.size()==1&&!RideData.identical(before,after)&&after.get(0).points.size()==4;
        assert RideData.identical(after,RideData.merge(after,keep));
        assert RideData.merge(keep,Arrays.asList(new RideData(RideData.PHONE,at+30000,at+150000,222,path.finish()))).size()==2;
        for(int days:new int[]{1,6,7,29,30}){
            long start=at-days*86400000L;
            list.add(new RideData(RideData.FILE,start,start+100000,100,Collections.emptyList()));
        }
        assert Arrays.equals(RideData.totals(list,LocalDate.of(2025,1,11),ZoneId.of("Asia/Shanghai")),new double[]{225,425,625,725});
        for(int i=0;i<20000;i++)path.add(3+i*.00001,1);
        assert path.finish().size()<=RideData.MAX_POINTS+1;
        assert path.finish().get(0).lat==1&&path.finish().get(path.finish().size()-1).lat>3.19;
        System.out.println("Ride history: time zones, coordinates, gaps, cloud priority, de-duplication, downsampling and totals passed");
    }
}
