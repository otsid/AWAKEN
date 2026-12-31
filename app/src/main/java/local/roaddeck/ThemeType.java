package local.roaddeck;

import android.graphics.Typeface;
import android.os.Build;
import android.widget.TextView;

/** One identity per preset. The same face is used by Canvas, TextClock and text controls. */
final class ThemeType {
    private static final String[] FAMILY={"sans-serif","sans-serif-condensed","serif","sans-serif-medium","sans-serif","sans-serif","sans-serif","sans-serif-medium","sans-serif-medium","sans-serif-medium","sans-serif","sans-serif"};
    private static final int[] WEIGHT={450,570,480,450,520,460,535,500,540,510,500,480};
    private static final float[] TRACK={.015f,.025f,.035f,.018f,.018f,.01f,.015f,0f,.01f,.013f,.014f,.008f};
    private static final Typeface[][] faces=new Typeface[Palette.NAMES.length][3];
    static void init(Main a){
        for(int i=0;i<Palette.NAMES.length;i++)for(int j=0;j<3;j++){
            if(faces[i][j]!=null)continue;
            String family=FAMILY[i];
            int weight=Math.min(880,WEIGHT[i]+(j==1?170:j==2?i==3?-110:230:0));
            if(i==Palette.PRISM&&j==2){family="sans-serif-light";weight=350;}
            Typeface base=Typeface.create(family,j==0||i==Palette.PRISM&&j==2?0:1);
            if(Build.VERSION.SDK_INT>=28)base=Typeface.create(base,weight,false);
            if(i==Palette.MIST||i==Palette.DOOM||i==Palette.DUSK||i==Palette.THUNDER)try{
                int w=i==Palette.THUNDER?(j==2?530:j==1?580:460):j==2?(i==Palette.DUSK?495:645):j==1?610:550;
                base=new Typeface.Builder(a.getAssets(),"dials/mist/Oxanium.ttf")
                    .setFontVariationSettings("'wght' "+w).setWeight(w).setFallback(FAMILY[i]).build();
            }catch(RuntimeException unavailable){/* retain system type */}
            faces[i][j]=base;
        }
    }
    // Text-sized figures must not use the extra-wide or cutout speedometer glyphs.
    private static final Typeface[] small={
        Typeface.create("sans-serif",Typeface.NORMAL),
        Typeface.create("sans-serif-medium",Typeface.NORMAL),
        Typeface.create("sans-serif",Typeface.BOLD)
    };
    static Typeface metric(int id,int role){
        if(id==Palette.SPORT||id==Palette.RUSH)return small[role];
        return faces[id][role];
    }
    static Typeface face(int id,int role){return faces[id][role];}
    static void apply(TextView t,int id,int role){
        t.setTypeface(face(id,role));
        t.setLetterSpacing(role==2?(id==1?-.012f:-.032f):TRACK[id]);
        t.setFontFeatureSettings("tnum");
        t.getPaint().setTextSkewX(role==2&&id==1?-.085f:0);
    }
    private ThemeType(){}
}
