package local.roaddeck;

public final class DriveModeCheck {
    private static void mapping(){
        byte[] b=new byte[39];
        DriveMode[] modes={DriveMode.ECO,DriveMode.STREET,DriveMode.SPORT};
        int[] colors={0xff31e884,0xffffda21,0xffe00020};
        for(int dir:new int[]{2,18,4,20,0,3,255}){
            b[19]=(byte)dir;
            for(int n:new int[]{1,2,3,'1','2','3',0,4,255}){
                b[18]=(byte)n;
                int i=n>='1'&&n<='3'?n-'1':n-1;
                DriveMode expected=dir==4||dir==20?DriveMode.R:
                    (dir==2||dir==18)&&i>=0&&i<3?modes[i]:null;
                AptCapture.Sample s=new AptCapture.Sample(11,b);
                assert s.mode()==expected&&s.gear().equals(expected==null?"—":expected.name());
                if(expected!=null)assert expected.color==(expected==DriveMode.R?0xffff8214:colors[i]);
                AptCapture.Sample conflict=new AptCapture.Sample(12,b,-1);
                assert conflict.mode()==null&&conflict.gear().equals("—");
                if(expected!=null)assert s.changedFields(conflict)==32&&conflict.changedFields(s)==32;
            }
        }
        assert DriveMode.from(null)==null;
        assert DriveMode.dashboard(null)==null&&DriveMode.dashboard(DriveMode.MISSING)==null;
        for(int i=0;i<=255;i++){
            DriveMode value=DriveMode.level(i);
            assert DriveMode.dashboard(value)==(i==0||i==255?null:value);
        }
        assert DriveMode.dashboard(DriveMode.R)==DriveMode.R;
        assert DriveMode.MISSING.name().equals("—");
    }
    public static void main(String[] args){
        mapping();
        DriveMode.Slot slot=new DriveMode.Slot();
        int count=0;
        for(int id:Palette.available())for(boolean expanded:new boolean[]{false,true})
        for(boolean guide:new boolean[]{false,true})for(int w:new int[]{300,456,704,1024,1584})
        for(int h:new int[]{120,200,360,488,600}){
            slot.layout(id,expanded,guide,w,h,w/20);
            int end=slot.x+slot.w;
            assert slot.x>=0&&slot.y>=0&&end<=w&&slot.y+slot.h<=h&&slot.w>0&&slot.h>0;
            if(id==Palette.SPORT||id==Palette.RUSH){
                float sx=w/(expanded?704f:456f);
                float right=expanded?(guide?482:704):guide?274:456;
                if(id==Palette.SPORT){
                    // Clear the speed unit and the ruler.
                    assert end<=(right-(expanded?75:56))*sx+1;
                    assert slot.y+slot.h<=h*(expanded?.17f:.13f)+1;
                }else{
                    assert end<=(right-(expanded?151:guide?0:116))*sx+1;
                    assert Math.abs(slot.x-DriveMode.rushX(!expanded,guide)*sx)<1;
                }
            }
            if(id==Palette.EVA)assert end<=(expanded?.309f:.48f)*w+1;
            if(id==Palette.DOOM)assert end<w*(guide?.49f:.51f);
            if(id==Palette.DUSK)assert slot.x-.208f*w>0&&end-.208f*w<w*.582f;
            count++;
        }
        for(int i=0;i<=100;i++){
            float f=i/100f;
            assert DriveMode.MIST_X>=402&&DriveMode.MIST_X+DriveMode.MIST_W<568;
            assert DriveMode.MIST_Y+DriveMode.MIST_H<=322+20*f-(201+22*f)*.75f;
            assert DriveMode.mistCenter(f)+DriveMode.mistSpeedWidth(f)/2+10<=458+30*f;
            assert 458+30*f+93<568+29*f;
            // Allow for the slanted numerals at all transition positions.
            assert DriveMode.thunderCenter(f)+DriveMode.THUNDER_MAX/2+12<DriveMode.thunderX(f);
            assert DriveMode.thunderX(f)+146<1149;
            assert DriveMode.thunderY(f)+68<502-144*f-24;
        }
        System.out.println("Drive modes: numeric/ASCII, direction, colors, conflicting frames, "+count+" dial bounds and 101 transition positions passed");
    }
}
