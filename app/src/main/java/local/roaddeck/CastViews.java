package local.roaddeck;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.EditText;

/** Only reads the selected AWAKEN page on the UI thread. Never measure or move live views. */
final class CastViews {
    static String text(TextView v){
        return v==null||v.getVisibility()!=View.VISIBLE?"":CastPage.str(v.getText());
    }
    static void add(CastPage.Cells out,TextView v){
        if(text(v).isEmpty())return;
        CastPage.Cell item=out.add(v.getText(),"",v.isSelected());
        item.enabled=v.isEnabled();
    }
    // For the dedicated button strips and read-only summary containers only.
    static void labels(CastPage.Cells out,View v){
        if(v==null||v.getVisibility()!=View.VISIBLE||v instanceof EditText)return;
        if(v instanceof TextView)add(out,(TextView)v);
        else if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)labels(out,group.getChildAt(i));
        }
    }
    static View map(Main a){
        if(a.wingPage&&a.roadMap.page.getParent()==a.wing)return a.roadMap.castSurface();
        if(a.screen==1&&a.roadMap.page.getParent()==a.motionContent())return a.roadMap.castSurface();
        if(a.screen==12&&a.vehicle.castPage()==VehicleCenter.POSITION)return a.vehicle.imports.castSurface();
        return null;
    }
    static boolean read(Main a,CastPage p){
        ViewGroup root=(ViewGroup)a.motionContent();
        View child=root.getChildAt(0);
        p.speed=text(a.speed);p.fix=text(a.status);
        switch(a.screen){
            case 1:
                if(child instanceof NavPage)((NavPage)child).castPage(p);
                else if(child==a.roadMap.page)a.roadMap.castPage(p);
                break;
            case 2:p.kind=CastPage.Kind.MUSIC;a.sound.castPage(p,true);break;
            case 4:a.apps.castPage(p);break;
            case 5:a.settings.castPage(p);break;
            case 10:if(child instanceof ThemeGallery)((ThemeGallery)child).castPage(p);break;
            case 12:a.vehicle.castPage(p);break;
        }
        return p.kind!=null;
    }
}
