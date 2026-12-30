package local.roaddeck;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import java.util.Arrays;

/** Local desktop key settings only. No unrestricted preference keys or vehicle operations. */
public final class PanelKeysProvider extends ContentProvider {
    /** User-initiated foreground handoff for systems that block cold provider starts. */
    public static final class Connect extends android.app.Activity {
        @Override protected void onCreate(Bundle state){
            super.onCreate(state);
            if(GeometryLink.isPanel(getCallingPackage()))setResult(RESULT_OK);
            finish();
        }
    }

    @Override public boolean onCreate(){return true;}

    @Override public Bundle call(String method,String arg,Bundle params){
        Context context=getContext();
        String[] packages=context==null?null:context.getPackageManager().getPackagesForUid(Binder.getCallingUid());
        String caller=getCallingPackage();
        if(packages==null||!GeometryLink.isPanel(caller)||!Arrays.asList(packages).contains(caller))
            throw new SecurityException("Unknown panel");
        // Activity.getPreferences() uses the activity's local class name.
        SharedPreferences prefs=context.getSharedPreferences(RoadMap.EXTERNAL_ONLY?Main.class.getName():"Main",Context.MODE_PRIVATE);
        synchronized(CastMapping.DECK){return exchange(prefs,method,params);}
    }
    private Bundle exchange(SharedPreferences prefs,String method,Bundle params){
        CastMapping deck=CastMapping.DECK;
        int[] current=deck.read(k->prefs.getInt(k,-1));
        int[] next=null;
        if("setV1".equals(method)&&params!=null){
            next=deck.replace(current,params.getInt("slot",-1),params.getInt("expected",-1),params.getInt("action",-1));
        }else if("resetV1".equals(method)&&params!=null){
            if(Arrays.equals(current,params.getIntArray("expected")))next=deck.defaults();
        }else if("readV1".equals(method))next=current;
        else throw new IllegalArgumentException("Unknown key operation");
        boolean accepted=next!=null;
        if(accepted&&!Arrays.equals(next,current)){
            SharedPreferences.Editor edit=prefs.edit();
            deck.saveChanges(current,next,edit::putInt);
            accepted=edit.commit();
        }
        Bundle reply=new Bundle();
        reply.putBoolean("accepted",accepted);
        reply.putIntArray("values",deck.read(k->prefs.getInt(k,-1)));
        reply.putIntArray("defaults",deck.defaults());
        reply.putStringArray("actions",deck.labels.clone());
        reply.putStringArray("buttons",CastKeys.BUTTONS.clone());
        reply.putIntArray("order",CastKeys.buttonOrder());
        return reply;
    }
    @Override public String getType(Uri uri){return null;}
    @Override public Cursor query(Uri uri,String[] p,String s,String[] a,String sort){throw new UnsupportedOperationException();}
    @Override public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
    @Override public int update(Uri uri,ContentValues values,String s,String[] a){throw new UnsupportedOperationException();}
    @Override public int delete(Uri uri,String s,String[] a){throw new UnsupportedOperationException();}
}
