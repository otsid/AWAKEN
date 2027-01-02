package local.roaddeck;

/** Encoder pixels only. No device density or phone window dimensions. */
final class CastLayout {
    static final int WIDTH=CastSize.WIDTH;
    final int height,footer,bottom,x,y,w,h,rail;
    final boolean fullscreen,menu;
    CastLayout(int height,boolean menu,boolean fullscreen){
        this.height=height;this.fullscreen=fullscreen;this.menu=menu;
        footer=height==CastSize.HEIGHT?112:menu?CastSize.menuHeight(height,height):0;
        bottom=height-footer;
        rail=Math.min(120,Math.round(bottom*.255f));
        x=fullscreen?0:rail;
        y=fullscreen?0:Math.round(rail*.49f);
        w=WIDTH-x-(fullscreen?0:18);
        h=bottom-y-(fullscreen?0:9);
    }
    // Reuse the 1584 x 720 MIST rail without stretching icons into the key strip.
    float mistRailScale(){return Math.min(WIDTH/1584f,rail/184f);}
    int mistRailExtra(){return Math.round(bottom/mistRailScale())-720;}
    static boolean secondary(int page,int vehicle){
        return page!=0&&CastKeys.allowedPage(page,vehicle);
    }
    static int first(int count,int capacity,int selected){
        return Math.max(0,Math.min(count-capacity,selected-capacity/2));
    }
    static int rows(int count,int cols){return Math.max(1,(count+cols-1)/cols);}
    static int offset(int index,int length,int count,int gap){
        return index*(length+gap)/count;
    }
    static int extent(int index,int length,int count,int gap){
        return offset(index+1,length,count,gap)-offset(index,length,count,gap)-gap;
    }
}
