package local.roaddeck;

import java.io.*;
import java.util.*;
import java.util.function.Predicate;
import local.roaddeck.PxcWire.Profile;

/** AWL2. Advertise only after approval. The decoder selects from the encoder's bounded offer. */
final class LinkSize {
    static final String ALPN="awaken-link/2";
    static final int HELLO=0x41574c32;
    private static final int OFFER=0x41574f32, MAX=10;
    static int dimension(int value)throws IOException{
        if(value<1||value>32768)throw new IOException("viewport");
        return value;
    }
    static int[] fit(int w,int h,int boxW,int boxH){
        if(w<=0||h<=0||boxW<=0||boxH<=0)throw new IllegalArgumentException("size");
        double scale=Math.min((double)boxW/w,(double)boxH/h);
        return new int[]{Math.max(1,(int)Math.round(w*scale)),Math.max(1,(int)Math.round(h*scale))};
    }
    static boolean sideKeys(int w,int h,int bar,int videoWidth,int videoHeight){
        if(w<=bar||h<=bar||h<5*bar)return false;
        return fit(videoWidth,videoHeight,w-bar,h)[0]>fit(videoWidth,videoHeight,w,h-bar)[0];
    }
    static Profile profile(int w,int h)throws IOException{
        int pixels=w*h;
        if(w<160||h<160||w>1920||h>1920||pixels>1920*1080||((w|h)&1)!=0)
            throw new IOException("AVC dimensions");
        return new Profile(w,h,pixels<480000?25:30,Math.max(1000000,Math.min(8000000,pixels*5)));
    }
    static List<Profile> candidates(int w,int h,int rx,int ry,Predicate<Profile> supported)throws IOException{
        dimension(w);dimension(h);dimension(rx);dimension(ry);
        // Plan for both receiver orientations. Never upscale the source to fill an unrelated aspect.
        int longSide=Math.max(rx,ry),shortSide=Math.min(rx,ry);
        double scale=Math.min(1,Math.min(Math.min(longSide,1920)/(double)Math.max(w,h),
                                         Math.min(shortSide,1080)/(double)Math.min(w,h)));
        List<Profile> list=new ArrayList<>();
        for(int edge:new int[]{1920,1280,960,640}){
            double k=Math.min(scale,edge/(double)Math.max(w,h));
            for(int align:new int[]{2,16}){
                int width=(int)(w*k)/align*align,height=(int)(h*k)/align*align;
                if(width>=160&&height>=160)add(list,profile(width,height),supported);
            }
        }
        // Some hardware exposes only common landscape formats.
        add(list,profile(1280,720),supported);
        add(list,profile(800,480),supported);
        return list;
    }
    private static void add(List<Profile> list,Profile p,Predicate<Profile> supported){
        for(Profile other:list)if(p.same(other))return;
        if(supported.test(p))list.add(p);
    }
    static Profile send(DataInputStream in,DataOutputStream out,List<Profile> list)throws IOException{
        if(list.isEmpty()||list.size()>MAX)throw new IOException("no encoder");
        out.writeInt(OFFER);out.writeByte(list.size());
        for(Profile p:list){out.writeShort(p.width);out.writeShort(p.height);}
        out.flush();
        int index=in.readUnsignedByte();
        if(index>=list.size())throw new IOException("decoder selection");
        return list.get(index);
    }
    static Profile receive(DataInputStream in,DataOutputStream out,Predicate<Profile> supported)throws IOException{
        if(in.readInt()!=OFFER)throw new IOException("version");
        int count=in.readUnsignedByte();
        if(count==0||count>MAX)throw new IOException("offer");
        int index=-1;
        Profile selected=null;
        for(int i=0;i<count;i++){
            Profile p=profile(in.readUnsignedShort(),in.readUnsignedShort());
            if(selected==null&&supported.test(p)){index=i;selected=p;}
        }
        if(selected==null)throw new IOException("no decoder");
        out.writeByte(index);out.flush();
        return selected;
    }
}
