package local.roaddeck;

/** Fit the whole rotated camera buffer in the available view, without stretching it. */
final class ScanFit {
    static final int ZOOM=2;
    // Camera1 zoom steps are device-specific percentages, not magnification factors.
    static int zoomIndex(java.util.List<Integer> ratios,int max){
        if(ratios==null)return 0;
        int best=0,distance=Integer.MAX_VALUE;
        for(int i=1;i<=max&&i<ratios.size();i++){
            Integer value=ratios.get(i);
            if(value==null||value<180||value>220)continue;
            int delta=Math.abs(value-100*ZOOM);
            if(delta<distance){best=i;distance=delta;}
        }
        return best;
    }
    final int width,height,guide;
    ScanFit(int w,int h,int sourceWidth,int sourceHeight,int rotation){
        boolean swap=rotation%180!=0;
        int x=swap?sourceHeight:sourceWidth,y=swap?sourceWidth:sourceHeight;
        double scale=Math.min((double)w/x,(double)h/y);
        width=(int)Math.round(x*scale);
        height=(int)Math.round(y*scale);
        guide=Math.round(Math.min(width,height)*.86f);
    }
}
