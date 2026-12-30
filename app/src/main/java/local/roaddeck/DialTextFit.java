package local.roaddeck;

/** Geometry may stretch; text uses the same number of physical pixels on both axes. */
final class DialTextFit {
    static float correction(float sx,float sy){
        return sx>0&&sy>0?sy/sx:1f;
    }
    static float fit(float size,float width,float available,float correction){
        if(size<=0||width<=0||available<=0||correction<=0)return size;
        return Math.min(size,size*available/(width*correction));
    }
    static float unitRoom(float width,float correction,float gap){
        return (float)Math.ceil(width*correction)+gap;
    }
    // Doom's 245-unit numerals lean left by 43 units. Leave room on the right for km/h.
    static int doomAdvance(int digit){return digit==1?126:216;}
    static float doomScale(float width,float aspect){
        return Math.min(420/width,Math.max(.92f,Math.min(1.12f,1/aspect)));
    }
    private DialTextFit(){}
    static float rulerPad(float bar){
        return Math.min(24f,bar*.065f);
    }
    static float rulerLabelWidth(float bar){
        float pad=rulerPad(bar);
        return Math.min((bar-2*pad)/8f*.79f,2*(pad-3));
    }
}
