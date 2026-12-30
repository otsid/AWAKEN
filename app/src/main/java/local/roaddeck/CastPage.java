package local.roaddeck;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;

/** Reused on the UI thread. Only the current, explicitly selected page supplies content. */
final class CastPage {
    enum Kind { NAV, MAP, DRIVE, MUSIC, APPS, APP_INFO, SETTINGS, GALLERY,
                BOARD, CONTROLLER, BIKES, PROFILE, LOCATION }
    static final class Cell {
        String text,value;
        boolean selected,enabled;
        Drawable icon;
    }
    static final class Cells {
        private final ArrayList<Cell> pool=new ArrayList<>();
        int size;
        Cell get(int index){return pool.get(index);}
        Cell add(CharSequence label){return add(label,"",false);}
        Cell add(CharSequence label,CharSequence value,boolean selected){
            if(size==pool.size())pool.add(new Cell());
            Cell cell=pool.get(size++);
            cell.text=str(label);cell.value=str(value);
            cell.selected=selected;cell.enabled=true;cell.icon=null;
            return cell;
        }
        void clear(){
            for(int i=0;i<size;i++){
                Cell cell=get(i);cell.text=cell.value=null;cell.icon=null;
            }
            size=0;
        }
    }
    // The page owns these references only until its canvas is drawn.
    final Cells tabs=new Cells(),items=new Cells(),actions=new Cells(),notes=new Cells(),
        brands=new Cells(),options=new Cells();
    interface Trail {void castRoute(android.graphics.Canvas c,int w,int h);}
    Trail trail;
    CastPage(){clear();}
    Kind kind;
    String title,subtitle,status,provider,elapsed,duration,speed,fix;
    Drawable hero;
    Bitmap image;
    int index,columns,rows;
    float progress;
    boolean playing,detail,split;
    static String str(CharSequence s){return s==null?"":s.toString();}
    void clear(){
        tabs.clear();items.clear();actions.clear();notes.clear();brands.clear();options.clear();
        kind=null;image=null;hero=null;speed=fix=title=subtitle=status=provider=elapsed=duration="";
        index=0;columns=rows=1;progress=0;playing=detail=split=false;trail=null;
    }
}
