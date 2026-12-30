package local.roaddeck;

public final class PaletteCheck {
    private static int cases;
    private static void check(boolean result){if(!result)throw new AssertionError("palette "+(cases+1));cases++;}
    public static void main(String[] args){
        check(Palette.mix(0xff000000,0xffffffff,.5f)==0xff808080);
        check(Palette.mix(0xff102050,0xff302010,.5f)==0xff202030);
        check(new Palette(-1,0,false,false).id==Palette.SPORT);
        check(new Palette(Integer.MAX_VALUE,-1,false,true).accent==Palette.COLORS[Palette.SPORT]);
        for(int id:Palette.available()){
            Palette preset=new Palette(id,0,false,false);
            check(Palette.mix(preset.muted,preset.accent,0)==preset.muted);
            check(Palette.mix(preset.muted,preset.accent,1)==preset.accent);
            check(preset.accent==Palette.COLORS[id]);
            check(preset.settingsAccent()==preset.accent);
            check(preset.tint(0xffffc68a)==preset.accent);
            check(preset.tint(0xff08151d)==preset.base);
            check(preset.tint(0x25ffbc77)==Palette.alpha(preset.accent,37));
            check(preset.tint(0xf011252e)==preset.panel);
            check(preset.tint(0xff762d27)==0xff762d27);
            for(int color:Palette.COLORS){
                Palette custom=new Palette(id,color,true,true);
                check(custom.accent==color&&custom.dim&&custom.photo);
                check(custom.tint(0xffffc587)==color);
                int tone=custom.settingsAccent();
                check((tone>>>24)==255);
                check((tone==color)==((id==Palette.MIST)==(color==Palette.COLORS[Palette.MIST])));
            }
        }
        check(Palette.TAGS.length==Palette.NAMES.length);
        check(Palette.PRISM==5&&Palette.NAMES[5].isEmpty());
        check(Palette.resolve(Palette.PRISM)==Palette.SPORT);
        check(Palette.COLORS.length==Palette.LABELS.length);
        check(Palette.BASE.length==Palette.NAMES.length&&Palette.PANELS.length==Palette.NAMES.length&&Palette.SUPPORT.length==Palette.NAMES.length);
        check(new Palette(5,0,false,false).accent==Palette.COLORS[Palette.SPORT]);
        check(new Palette(5,0xff81bfff,false,false).accent==0xff81bfff);
        check(Palette.shift(5)==20&&Palette.shift(135)==120);
        check(!Palette.red(34,35)&&Palette.red(35,35));
        check(!Palette.red(-1,20));
        check(Palette.matrixCells(-1)==0&&Palette.matrixCells(250)==160);
        check(Palette.rushSpeed(-1,true).equals("—"));
        check(Palette.rushSpeed(4,true).equals("04")&&Palette.rushSpeed(4,false).equals("4"));
        check(Palette.rushSpeed(111,true).equals("111"));
        check(Palette.sizePercent(78)==80&&Palette.sizePercent(119)==115);
        check(Palette.NAMES[6].equals("初号机")&&Palette.EVA==6);
        check(!EvaMode.burst(0,false,44,45));check(EvaMode.burst(0,false,45,45));
        check(EvaMode.burst(0,true,40,45));check(!EvaMode.burst(0,true,39,45));
        check(!EvaMode.burst(0,true,-1,45));check(!EvaMode.burst(1,true,90,45));
        check(EvaMode.burst(2,false,0,45));check(EvaMode.bars(.0f)==0&&EvaMode.bars(1.1f)==22);
        check(EvaMode.shift(11)==20&&EvaMode.shift(115)==100);
        java.util.Set<Integer> registered=new java.util.HashSet<>();
        for(int id:Palette.available()){
            check(registered.add(id));
            check(id>=0&&id<Palette.NAMES.length&&id<Palette.COLORS.length);
            check(!Palette.TAGS[id].isEmpty());
        }
        for(int existing:new int[]{1,4,6,7,8})check(registered.contains(existing));
        check(Palette.DOOM==8&&Palette.NAMES[8].equals("Doom")&&Palette.TAGS[8].equals("DOOM"));
        check(Palette.resolve(8)==8&&new Palette(8,0,false,false).accent==0xff65ffb4);
        check(new Palette(8,0xff82ff9a,false,false).accent==0xff82ff9a);
        check(!Palette.energySide(8,1000,240,1,false));
        check(Palette.MIST==7&&Palette.NAMES[7].contains("MIST"));
        int[] copy=Palette.available();int first=copy[0];copy[0]=-1;check(Palette.available()[0]==first);
        for(int id:new int[]{0,2,3,5,-2,Integer.MAX_VALUE}){
            Palette old=new Palette(id,0xff81bfff,true,true);
            check(old.id==Palette.SPORT&&old.accent==0xff81bfff&&old.photo&&old.dim);
        }
        for(int id:Palette.available()){
            check(Palette.resolve(id)==id);
            check(!Palette.NAMES[id].isEmpty());
        }
        check(Palette.SPORT==1&&Palette.NAMES[1].equals("KTM风格")&&Palette.TAGS[1].equals("KTM"));
        check(Palette.galleryRow(240,5,5,44,62)==44);
        for(int height:new int[]{100,160,192,240,270,400,600}){
            for(int n:new int[]{1,3,5,6,12,32}){
                int row=Palette.galleryRow(height,n,5,44,62);
                check(row>=44&&row<=62);
                check(row==44||row*n+5*(n-1)<=height);
            }
        }
        check(Palette.NAMES[4].equals("极速光轨"));
        check(Palette.NAMES[6].equals("初号机"));
        for(int id:new int[]{Palette.SPORT,Palette.RUSH}){
            for(int density=1;density<=5;density++){
                check(Palette.energySide(id,724*density,167*density,density,false));
                check(Palette.energySide(id,724*density,167*density,density,true));
                check(!Palette.energySide(id,550*density,166*density,density,true));
                check(!Palette.energySide(id,740*density,118*density,density,false));
                check(Palette.energyWidth(724*density,density)<230*density);
            }
        }
        check(!Palette.energySide(Palette.EVA,760,185,1,false));
        System.out.println(cases+" theme cases passed");
    }
}
