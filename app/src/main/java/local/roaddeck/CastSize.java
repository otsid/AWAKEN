package local.roaddeck;

/** Compose the dashboard at the height granted by the receiver, independently of the phone. */
final class CastSize {
    static final int WIDTH=1024,HEIGHT=600;
    static int panelHeight(int width,int height,boolean full){
        return full&&width==WIDTH&&(height==480||height==488)?height:HEIGHT;
    }
    // Fit unfamiliar video sizes without cropping controls or stretching text.
    static int span(int source,int other,int target,int otherTarget){
        return Math.min(target,Math.max(1,Math.round(source*(otherTarget/(float)other))));
    }
    static int menuHeight(int panel,int content){
        return panel-content>=100?panel-content:panel<HEIGHT?76:112;
    }
    static int mistExtra(int height){return Math.round(height*1584f/WIDTH)-720;}
    // Keep the moving marker inside both ends of the calibration track.
    static float patternX(long sent,int fps){
        int half=2*fps;
        long phase=sent%(2*half);
        return 64+896f*Math.min(phase,2*half-phase)/half;
    }
    // Split only before the real bottom dock, never through a page or an open overlay.
    static int split(int height,int sourceHeight,int dockTop,boolean overlay){
        return split(height,sourceHeight,dockTop,overlay,HEIGHT);
    }
    static int split(int height,int sourceHeight,int dockTop,boolean overlay,int panel){
        if(overlay||dockTop<=0||dockTop>=sourceHeight||panel-height<58)return height;
        int y=(int)Math.round((double)dockTop*height/sourceHeight);
        return y>=height*2/3&&y<height?y:height;
    }
    static int[] fit(int width,int height){
        return fit(width,height,HEIGHT);
    }
    static int[] fit(int width,int height,int panel){
        if(width<=0||height<=0||panel<=0)throw new IllegalArgumentException("empty dashboard");
        double scale=Math.min((double)WIDTH/width,(double)panel/height);
        return new int[]{Math.max(2,2*(int)Math.round(width*scale/2)),
                         Math.max(2,2*(int)Math.round(height*scale/2))};
    }
}
