package local.roaddeck;
import static local.roaddeck.CastLayout.*;

public final class CastLayoutCheck {
    static void check(boolean test){
        if(!test)throw new AssertionError();
    }
    static void grid(int length,int count,int gap){
        int end=-gap;
        for(int i=0;i<count;i++){
            int x=offset(i,length,count,gap),size=extent(i,length,count,gap);
            check(x==end+gap&&size>0);
            end=x+size;
        }
        check(end==length);
    }
    public static void main(String[] args){
        for(int i=-1;i<=13;i++)for(int sub=-1;sub<=5;sub++)
            check(secondary(i,sub)==(i==1||i==2||i==4||i==5||i==10||i==12&&sub>=0&&sub<=4));
        for(int height:new int[]{480,488,600})for(boolean keys:new boolean[]{false,true})
            for(boolean full:new boolean[]{false,true}){
                CastLayout l=new CastLayout(height,keys,full);
                check(l.footer==(height==600?112:keys?76:0));
                check(l.h>=340&&l.w>=886&&l.x+l.w<=1024&&l.y+l.h<=l.bottom&&l.bottom+l.footer==height);
                check(full?(l.x==0&&l.y==0&&l.w==1024&&l.h==l.bottom):(l.x==l.rail&&l.y>0));
                if(!full){
                    float scale=l.mistRailScale();
                    int extra=l.mistRailExtra();
                    check(scale*163<l.x&&scale*21>=11);
                    int previous=95; // bottom of the logo
                    for(int i=0;i<5;i++){
                        int y=119+i*113+(2*i+1)*extra/10;
                        check(y>previous);
                        previous=y+91;
                    }
                    check(previous<700+extra&&(700+extra)*scale<l.bottom);
                }
                for(int n=1;n<=6;n++){grid(l.w,n,10);grid(l.h-60,n,10);}
                grid(l.h-99-61,4,6);
                grid(l.w-190,2,9);grid(l.h,5,8);
                NavLayout nav=new NavLayout(l.w,l.h,Math.min(l.w/600f,l.h/230f));
                check(!nav.stacked&&nav.height==l.h);
                for(NavLayout.Box b:nav.keys)check(b.x>=0&&b.y>=0&&b.bottom()<=l.h&&b.right()<=l.w);
            }
        for(int n=1;n<=60;n++)for(int k=1;k<=9;k++)for(int i=0;i<n;i++){
            int start=first(n,k,i);
            check(start>=0&&start<=i&&start+k>i&&start+Math.min(n,k)<=n);
        }
        System.out.println("AE5 secondary layouts passed");
    }
}
