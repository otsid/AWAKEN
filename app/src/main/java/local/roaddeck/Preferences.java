package local.roaddeck;

import android.content.Intent;
import android.graphics.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import local.roaddeck.SettingsStyle.Icon;

final class Preferences {
    private final Main a;
    private LinearLayout root,body;
    private SettingsStyle ui;
    private int group;
    private static final String[] GROUPS={"桌面","导航","设备","车辆连接"};
    private static final class Entry {
        final String name;
        final TextView value;
        final Icon icon;
        android.graphics.drawable.Drawable glyph;
        Entry(String name,TextView value,Icon icon){this.name=name;this.value=value;this.icon=icon;}
    }
    private final java.util.ArrayList<Entry> entries=new java.util.ArrayList<>();
    private String section(int index,boolean wing){
        return wing&&index==0?"主题与壁纸":wing&&index==1?"导航设置":GROUPS[index];
    }
    void castPage(CastPage p){
        p.kind=CastPage.Kind.SETTINGS;p.index=group;
        for(int i=0;i<GROUPS.length;i++)p.tabs.add(section(i,a.wingPage),"",i==group);
        for(Entry e:entries){
            if(e.value==webState)continue; // Phone-only key management.
            if(e.glyph==null){
                e.glyph=ui.symbol(e.icon,ui.accent,20);
                e.glyph.setBounds(0,0,32,32);
            }
            p.items.add(e.name,CastViews.text(e.value),false).icon=e.glyph;
        }
    }
    private boolean compact;
    private TextView home,gps,fusion,map,embedded,guide,play,motion,messages;
    final AmapWebPage web;
    private TextView webState;
    final CastPanel cast;
    final CarLink car;
    private final AppEdition edition;
    private final String version;
    Preferences(Main main){
        a=main;web=new AmapWebPage(a);cast=new CastPanel(main);car=new CarLink(main);
        AppEdition installed=AppEdition.PERSONAL;
        try(java.io.InputStream stream=a.getAssets().open(AppEdition.ASSET)){
            installed=AppEdition.read(stream);
        }catch(java.io.IOException missing){/* Personal builds have no share marker. */}
        edition=installed;
        String name="";
        try{name=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;}
        catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        version=name;
    }
    private final ReleaseUpdate updates=new ReleaseUpdate();
    boolean publicEdition(){return edition==AppEdition.PUBLIC;}
    private void about(){
        String cloud=AppEdition.cloud(VehicleCenter.CLOUD_BATTERY,VehicleCenter.CLOUD_TIRE);
        if(RoadMap.EXTERNAL_ONLY){
            if(VehicleCenter.USER_KEYS)cloud+="（需自备接口授权）";
            String accounts=a.vehicle.imports.directLogin()?"直接登录、手填授权或导入 JSON":"手填授权或导入 JSON";
            new DriveDialog.Builder(a).setTitle("关于 AWAKEN")
                .setMessage(edition.label+"  ·  "+version+"\n\n小牛和九号  "+accounts+
                        "\n极核  可绑定车架号 · "+cloud+
                        "\n\n使用手机地图导航，无需填写 Key。支持系统定位、骑行记录、车机投屏和五键设置。无内嵌地图和在线天气。检查更新时会访问 GitHub。")
                .setPositiveButton("检查更新",(d,i)->updates.check(a,version))
                .setNeutralButton("使用说明",(d,i)->a.externalGuideHelp())
                .setNegativeButton("关闭",null).show();
            return;
        }
        String login=a.vehicle.imports.directLogin()?"直接登录或导入 JSON":"可导入 JSON，未提供直接登录";
        new DriveDialog.Builder(a).setTitle("关于 AWAKEN")
            .setMessage(edition.label+"  ·  "+version+
                "\n\n高德地图  "+AppEdition.mapState(a.roadMap.bundled(),a.roadMap.source())+
                "\n小牛和九号  "+login+"\n极核云服务  "+cloud+
                "\n\n本地骑行记录、车机投屏和五键设置均保留。"+
                (edition==AppEdition.PERSONAL?"":"\n测试版与个人版共用包名和应用数据，安装时会互相覆盖。"))
            .setNegativeButton("关闭",null).show();
    }

    View view(){
        if(root==null)root=a.box(true,0,0);
        refresh();
        return root;
    }
    private void set(TextView view,String text){
        if(view!=null&&!text.contentEquals(view.getText()))view.setText(text);
    }
    void refresh(){
        if(root==null||a.screen!=5)return;
        if(ui==null||ui.p!=a.skins.colors||compact!=compact())draw();
        if(group==0){
            set(home,a.prefs.getBoolean("desktop.map",false)?(RoadMap.EXTERNAL_ONLY?"导航":"地图"):"仪表");
            set(motion,a.motion.summary());
        }else if(group==1){
            set(webState,web.status());
            set(map,Directions.NAMES[a.mapIndex()]);
            set(embedded,RoadMap.EXTERNAL_ONLY?a.travelMode().label:a.roadMap.enabled()?"已开启":a.roadMap.bundled()?"待启用":"待配置");
            set(guide,!a.prefs.getBoolean("guideConsent",false)?"已关闭":a.allowed()?"已开启":"待授权");
            set(gps,a.prefs.getBoolean("gps",false)?"已开启":"已关闭");
            set(fusion,a.prefs.getBoolean("location.amap",false)?"已开启":"已关闭");
        }else{
            set(play,a.allowed()?"已授权":"未授权");
            set(messages,a.messages.state());
        }
    }
    private boolean compact(){return a.getResources().getConfiguration().screenWidthDp<610;}
    void castTurn(int step){
        int next=(group+step+4)%4;
        if(next==3){a.vehicle.openSettings();return;}
        group=next;draw();refresh();a.motion.reveal(body,false);
    }
    private void draw(){
        ui=new SettingsStyle(a);compact=compact();
        root.removeAllViews();home=gps=fusion=map=embedded=guide=play=motion=messages=null;
        boolean stacked=a.getResources().getConfiguration().screenWidthDp<480;
        root.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        LinearLayout rail=a.box(stacked,0,3);
        boolean wing=a.wingPage&&!stacked;
        if(!wing)ui.surface(rail,ui.panel,ui.line,18);
        else{
            TextView title=ui.label("设置",23,ui.ink,true);
            title.setPadding(a.dp(10),0,0,0);a.add(rail,title,0,34);
        }
        if(stacked)a.add(root,rail,0,46);
        else a.add(root,rail,wing?1.38f:compact?1.1f:1,0);
        if(wing){
            View divider=new View(a);divider.setBackgroundColor(ui.line);
            root.addView(divider,new LinearLayout.LayoutParams(1,-1));
        }
        entries.clear();String[] names=GROUPS;
        Icon[] icons={Icon.DESKTOP,Icon.NAV,Icon.DEVICE,Icon.CAR};
        for(int i=0;i<names.length;i++){
            int which=i;
            String name=section(i,wing);
            TextView t=ui.tab(name,icons[i],i==group,true,compact,()->{
                if(which==3){a.vehicle.openSettings();return;}
                if(group!=which){group=which;draw();refresh();a.motion.reveal(body,false);}
            });
            if(wing){
                ui.surface(t,i==group?ui.wash:0,0,10);
                t.setTextColor(i==group?ui.accent:ui.muted);
                t.setCompoundDrawablesWithIntrinsicBounds(ui.symbol(icons[i],i==group?ui.accent:ui.muted,17),null,null,null);
                t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);t.setPadding(a.dp(9),0,0,0);
                t.setCompoundDrawablePadding(a.dp(8));
            }
            t.setContentDescription(i==3?names[i]:"设置 · "+names[i]);a.add(rail,t,1,0);
        }
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        root.addView(scroll,stacked?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(0,-1,3.7f));
        body=a.box(false,0,0);
        body.setMinimumHeight(a.dp(group==0?174:270));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        if(wing){
            body.setPadding(a.dp(16),0,a.dp(12),0);
            android.graphics.drawable.GradientDrawable line=new android.graphics.drawable.GradientDrawable();
            line.setColor(ui.line);line.setSize(1,1);
            body.setDividerDrawable(line);body.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            TextView title=ui.label(group==0?Palette.NAMES[Palette.WING]:GROUPS[group],22,ui.ink,true);
            body.addView(title,new LinearLayout.LayoutParams(-1,a.dp(37)));
        }
        if(group==0){
            if(wing)card(row(),Icon.WALL,"主题库",()->a.go(10)).setText(Palette.NAMES[Palette.WING]);
            else feature();
            LinearLayout row=row();
            home=card(row,Icon.LAYOUT,"首页",()->{
                boolean use=!a.prefs.getBoolean("desktop.map",false);
                if(use&&!RoadMap.EXTERNAL_ONLY&&!a.roadMap.enabled()){a.tell(a.roadMap.bundled()?"请先启用内嵌地图":"请先配置内嵌地图");return;}
                a.prefs.edit().putBoolean("desktop.map",use).apply();refresh();
            });
            row=row();
            card(row,Icon.LIGHT,"切换明暗",()->{a.skins.dim();refresh();}).setText(ui.p.dim?"暗色":"亮色");
            motion=card(wing?row():row,Icon.MOTION,"动效设置",a.motion::show);
            if(wing){
                card(row(),Icon.LAYOUT,"大仪表配色",()->{
                    a.prefs.edit().putBoolean("wing.day",!a.prefs.getBoolean("wing.day",false)).apply();draw();refresh();
                }).setText(a.prefs.getBoolean("wing.day",false)?"日间":"夜间");
                card(row(),Icon.MOTION,"加速动效",()->{
                    a.prefs.edit().putBoolean("wing.stars",!a.prefs.getBoolean("wing.stars",false)).apply();draw();refresh();
                }).setText(a.prefs.getBoolean("wing.stars",false)?"单束":"多束");
                body.setMinimumHeight(a.dp(318));
            }
        }else if(group==1){
            LinearLayout row=row();
            map=card(row,Icon.MAP,"导航应用",a::mapPref);
            embedded=RoadMap.EXTERNAL_ONLY?card(row,Icon.ROUTE,"出行方式",a::chooseTravelMode)
                :card(row,Icon.ROUTE,"内嵌地图",a.roadMap::configure);
            row=row();
            card(row,Icon.HOUSE,"设置家",()->a.search("家"));
            card(row,Icon.WORK,"设置公司",()->a.search("公司"));
            row=row();
            guide=card(row,Icon.BELL,"导航提示",a::guidanceDialog);
            gps=card(row,Icon.GPS,"仪表定位",()->{
                if(a.prefs.getBoolean("gps",false)){
                    a.prefs.edit().putBoolean("gps",false).apply();a.stopGps();a.reset("点击开启车速");
                }else a.enable();
                refresh();
            });
            row=row();
            if(RoadMap.EXTERNAL_ONLY)card(row,Icon.INFO,"导航说明",a::externalGuideHelp);
            else fusion=card(row,Icon.FUSION,"高德融合",a::fusedLocationDialog);
            card(row,Icon.INFO,"定位详情",a.hub::details);
            webState=card(row(),Icon.MAP,"高德 Web 服务 Key",web::settings);
        }else{
            LinearLayout row=row();
            card(row,Icon.CONTROL,"控制中心",a.desktop::controls);
            play=card(row,Icon.MUSIC,"播放授权",a::connect);
            row=row();
            card(row,Icon.BLUETOOTH,"蓝牙",a.desktop::bluetooth);
            row.getChildAt(0).setOnLongClickListener(v->{a.hub.bluetooth();return true;});
            card(row,Icon.SYSTEM,"系统设置",()->a.open(new Intent(Settings.ACTION_SETTINGS)));
            row=row();
            card(row,Icon.CAST,"车机连接",car::show);
            card(row,Icon.KEYS,"五键映射",cast::mapping);
            row=row();
            card(row,Icon.RIDE,"骑行助手",a.vehicle.assistant::show);
            card(row,Icon.CHART,"骑行状态",a.vehicle.assistant::status);
            row=row();
            messages=card(row,Icon.BELL,"消息提醒",a.messages::settings);
            card(row,Icon.INFO,"关于 AWAKEN",this::about).setText(edition.label+"  ·  "+version);
        }
    }
    private LinearLayout row(){
        LinearLayout row=a.box(true,0,0);
        body.addView(row,new LinearLayout.LayoutParams(-1,0,1));
        return row;
    }
    private void arrow(LinearLayout card){
        ImageView arrow=new ImageView(a);
        arrow.setImageDrawable(ui.symbol(Icon.MORE,ui.muted,16));
        card.addView(arrow,new LinearLayout.LayoutParams(a.dp(16),a.dp(16)));
    }
    private TextView card(LinearLayout row,Icon icon,String name,Runnable task){
        boolean wing=a.wingPage&&a.getResources().getConfiguration().screenWidthDp>=480;
        LinearLayout tile=a.box(true,0,wing?1:compact?5:9);
        if(!wing)ui.surface(tile,ui.paper,ui.line,16);
        ui.clickable(tile,task);
        a.add(row,tile,1,0);
        if(!compact&&!wing){
            int size=a.dp(34);
            tile.addView(ui.badge(icon),new LinearLayout.LayoutParams(size,size));
        }
        TextView label=ui.label(name,16,ui.ink,true);
        label.setPadding(a.dp(compact?2:9),0,0,0);
        tile.addView(label,new LinearLayout.LayoutParams(0,-1,1.2f));
        TextView value=ui.label("",13,ui.muted,false);
        value.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        value.setPadding(0,0,a.dp(4),0);
        tile.addView(value,new LinearLayout.LayoutParams(0,-1,1));
        if(compact){
            value.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){value.setVisibility(s.length()==0?View.GONE:View.VISIBLE);}
                public void afterTextChanged(android.text.Editable s){}
            });
            value.setVisibility(View.GONE);
        }
        if(icon!=Icon.LAYOUT&&icon!=Icon.LIGHT&&icon!=Icon.GPS)arrow(tile);
        entries.add(new Entry(name,value,icon));
        return value;
    }
    private void feature(){
        LinearLayout hero=a.box(true,0,10);
        ui.surface(hero,ui.wash,ui.line,18);ui.clickable(hero,()->a.go(10));
        a.add(body,hero,1.18f,0);
        LinearLayout text=a.box(false,0,0);
        text.setPadding(a.dp(8),0,0,0);
        hero.addView(text,new LinearLayout.LayoutParams(0,-1,1.2f));
        text.addView(ui.label("主题与壁纸",21,ui.ink,true),new LinearLayout.LayoutParams(-1,0,1.35f));
        String theme=Palette.NAMES[ui.p.id]+(ui.p.photo?"  ·  自定义壁纸":"  ·  主题壁纸");
        TextView caption=ui.label(theme,13,ui.accent,false);
        entries.add(new Entry("主题与壁纸",caption,Icon.DESKTOP));
        text.addView(caption,new LinearLayout.LayoutParams(-1,0,1));
        // A small landscape drawn in the current accent keeps the user's wallpaper private.
        View landscape=new View(a){
            final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
            final Path hills=new Path();
            @Override protected void onDraw(Canvas c){
                float w=getWidth(),h=getHeight();
                pen.setColor(ui.accent);c.drawCircle(.69f*w,.31f*h,.20f*h,pen);
                for(int i=0;i<3;i++){
                    hills.rewind();hills.moveTo(.04f*w,.94f*h);
                    float peak=w*(.40f+i*.19f);
                    hills.cubicTo(.24f*w,h,peak-.14f*w,h*(.12f+i*.23f),peak,h*(.21f+i*.22f));
                    hills.cubicTo(peak+.12f*w,h*(.28f+i*.23f),.83f*w,.84f*h,.96f*w,.94f*h);
                    hills.close();pen.setColor(Palette.mix(ui.wash,ui.accent,.24f+.32f*i));c.drawPath(hills,pen);
                }
            }
        };
        hero.addView(landscape,new LinearLayout.LayoutParams(0,-1,1));
        arrow(hero);
    }
}
