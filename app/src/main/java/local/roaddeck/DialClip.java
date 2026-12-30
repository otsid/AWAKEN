package local.roaddeck;

import android.graphics.*;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Generated frames shared by the two dashboard layouts and the preview.
 * Decode away from the UI, with at most one pending job. A reversal or a late
 * draw always requests the current timestamp instead of replaying a queue. */
final class DialClip {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService decoder=Executors.newSingleThreadExecutor();
    private final LruCache<Integer,Bitmap> recent;
    private final String pattern;
    private final int last,loopFrom;
    private Bitmap latest;
    private int latestIndex=-1;
    private final Bitmap[] endpoints=new Bitmap[2];
    private boolean loading,closed;
    private final boolean[] failed;
    private int wanted=-1,generation,direction;
    private View target;
    DialClip(Main host,String pattern,int last,int capacity){
        this(host,pattern,last,capacity,-1);
    }
    DialClip(Main host,String pattern,int last,int capacity,int loopFrom){
        this.loopFrom=loopFrom;
        this.pattern=pattern;this.last=last;
        recent=new LruCache<>(capacity);failed=new boolean[last+1];
    }
    private Bitmap lookup(int index){
        if(index==0)return endpoints[0];
        if(index==last)return endpoints[1];
        return recent.get(index);
    }
    // The first frame stays resident. Reading it for a dissolve must not
    // change the decode direction or replace the current request.
    Bitmap first(){return endpoints[0];}
    Bitmap at(int index,View view){
        wanted=index;target=view;
        Bitmap hit=lookup(index);
        if(hit==null)request();
        return hit;
    }
    // Only the continuous clip uses read-ahead. Keep the last good image on
    // screen when a decode is late instead of flashing back to the poster.
    Bitmap nearest(int index,View view){
        if(wanted!=index)direction=index>wanted||(loopFrom>=0&&index>=loopFrom)?1:-1;
        wanted=index;target=view;
        Bitmap hit=lookup(index);
        if(hit!=null){latest=hit;latestIndex=index;}
        request();
        return latest;
    }
    private int nextFrame(){
        if(wanted<0||wanted>last||failed[wanted])return -1;
        if(lookup(wanted)==null)return wanted;
        if(direction==0||recent.maxSize()<4)return -1;
        // Two ahead and one behind cover direction changes. The cache must
        // hold this entire window so read-ahead cannot evict its own entries.
        for(int i=1;i<=3;i++){
            int index=wanted+direction*(i==3?-1:i);
            if(loopFrom>=0&&index>last)index=loopFrom+index-last-1;
            if(index>=0&&index<=last&&!failed[index]&&lookup(index)==null)return index;
        }
        return -1;
    }
    private void request(){
        if(loading||closed)return;
        final int frame=nextFrame(),ticket=generation;
        if(frame<0)return;
        final boolean continuous=direction!=0;
        loading=true;
        decoder.execute(()->{
            Bitmap result=SourceArt.render(pattern,frame/(float)Math.max(1,last));
            if(continuous&&result!=null)result.prepareToDraw();
            final Bitmap image=result;
            ui.post(()->{
                loading=false;
                if(closed)return;
                if(generation==ticket){
                    if(image==null)failed[frame]=true;
                    else if(frame==0)endpoints[0]=image;
                    else if(frame==last)endpoints[1]=image;
                    else recent.put(frame,image);
                    boolean improved=image!=null&&wanted>=0&&
                        (latest==null||Math.abs(frame-wanted)<Math.abs(latestIndex-wanted));
                    if(continuous&&improved){
                        latest=image;latestIndex=frame;
                    }
                    if(target!=null&&target.isAttachedToWindow()&&(!continuous||improved))
                        target.postInvalidateOnAnimation();
                }
                request();
            });
        });
    }
    void detach(View view){
        if(target==view){target=null;wanted=latestIndex=-1;latest=null;direction=0;}
    }
    void trim(){
        generation++;wanted=latestIndex=-1;latest=null;target=null;direction=0;
        java.util.Arrays.fill(failed,false);
        recent.evictAll();endpoints[0]=endpoints[1]=null;
    }
    void close(){closed=true;target=null;trim();decoder.shutdownNow();}
}
