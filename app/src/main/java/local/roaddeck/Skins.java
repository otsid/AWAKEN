package local.roaddeck;

import android.app.Activity;

import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Per-activity palette and artwork. Do not recreate the activity or tear down a media session on a change. */
final class Skins {
    static final int PICK=821;
    final DashboardArt art;
    final DialClip evaClip,doomClip;
    private final Main a;
    Palette colors;
    boolean showTrail,motion,rushZeros,rushTrails;
    int rushShift,rushScale,evaMode,evaShift;
    private final WeakHashMap<View,Binding> bindings=new WeakHashMap<>();
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final File file;
    private Bitmap wallpaper;
    private boolean closed;
    private int imageJob;
    private static final class Binding{
        int foreground,fill,border,radius,icon=-1,size,iconColor,role;
        boolean text,background;
    }
    Skins(Main owner){
        a=owner;
        evaClip=new DialClip(a,"dials/eva/a%02d.webp",EvaTransition.LAST,7);
        doomClip=new DialClip(a,"dials/doom/motion/d%03d.jpg",DoomMotion.LAST,5,DoomMotion.CRUISE);
        ThemeType.init(a);art=new DashboardArt(a);file=new File(a.getNoBackupFilesDir(),"dashboard-photo.jpg");
        select();
    }
    private void select(){
        int saved=a.prefs.getInt("skin",Palette.SPORT);
        int resolved=Palette.resolve(saved);
        if(saved!=resolved)a.prefs.edit().putInt("skin",resolved).apply();
        colors=new Palette(resolved,a.prefs.getInt("skin.accent",0),
            a.prefs.getInt("shade",0)!=0,a.prefs.getBoolean("skin.photo",false));
        evaMode=a.prefs.getInt("eva.mode",0);evaShift=EvaMode.shift(a.prefs.getInt("eva.shift",45));
        rushShift=Palette.shift(a.prefs.getInt("rush.shift",35));
        rushScale=Palette.sizePercent(a.prefs.getInt("rush.scale",100));
        rushZeros=a.prefs.getBoolean("rush.zeros",true);
        rushTrails=a.prefs.getBoolean("rush.trails",true);
        motion=a.prefs.getBoolean("skin.motion",true);
        if(resolved!=Palette.DOOM||!motion)doomClip.trim();
        showTrail=a.prefs.getBoolean("skin.trail."+colors.id,colors.id==Palette.RIDGE);
    }
    void loadPhoto(){
        if(!colors.photo||wallpaper!=null||!file.isFile())return;
        final int ticket=++imageJob;
        io.execute(()->{
            Bitmap image=BitmapFactory.decodeFile(file.getAbsolutePath());
            a.runOnUiThread(()->{
                if(closed||ticket!=imageJob||!colors.photo)return;
                wallpaper=image;
                if(image==null){a.prefs.edit().remove("skin.photo").apply();select();}
                a.background.setBackground(art.wall(colors,wallpaper));
            });
        });
    }
    private Binding binding(View v){
        Binding b=bindings.get(v);if(b==null){b=new Binding();bindings.put(v,b);}return b;
    }
    void text(TextView t,int color){
        Binding b=binding(t);b.text=true;b.foreground=color;t.setTextColor(colors.tint(color));
        ThemeType.apply(t,colors.id,b.role);
    }
    void font(TextView v,int role){
        Binding b=binding(v);b.role=role;ThemeType.apply(v,colors.id,role);
    }
    void background(View v,int fill,int border,int radius){
        Binding b=binding(v);b.background=true;b.fill=fill;b.border=border;b.radius=radius;
        applyBackground(v,b);
    }
    Drawable surface(int color,int border,int radius,int role){
        return new ThemeSurface(a,color,border,radius,role);
    }
    private void applyBackground(View v,Binding b){
        int fill=colors.tint(b.fill),border=colors.tint(b.border);
        if(fill==0&&border==0){if(v.getBackground() instanceof ThemeSurface)v.setBackground(null);return;}
        // Keep bitmap crops, map content, progress tracks and tiny swatches smooth.
        if(v instanceof ImageView||b.fill==0xff152a31||b.radius<12||b.radius>=25){
            android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();
            d.setColor(fill);
            int radius=b.radius==18&&b.fill==0xff152a31?colors.radius(22)-4:colors.radius(b.radius);
            d.setCornerRadius(a.dp(radius));
            if(border!=0)d.setStroke(Math.max(1,a.dp(1)/2),border);
            v.setBackground(d);return;
        }
        int role=v instanceof TextView?ThemeSurface.KEY:Color.alpha(fill)>160?ThemeSurface.PANEL:ThemeSurface.ROW;
        v.setBackground(surface(fill,border,b.radius,role));
    }
    void icon(TextView t,int index,int color,int size){
        Binding b=binding(t);b.icon=index;b.iconColor=color;b.size=size;
        t.setCompoundDrawablesWithIntrinsicBounds(Studio.icon(index,colors.tint(color),a.dp(size)),null,null,null);
    }
    private void refresh(){
        select();
        for(View v:new ArrayList<>(bindings.keySet())){
            Binding b=bindings.get(v);if(b==null||v==null)continue;
            if(b.background&&v!=a.play&&(b.fill!=0||b.border!=0))applyBackground(v,b);
            if(b.text)((TextView)v).setTextColor(colors.tint(b.foreground));
            if(v instanceof TextView)ThemeType.apply((TextView)v,colors.id,b.role);
            if(b.icon>=0)((TextView)v).setCompoundDrawablesWithIntrinsicBounds(
                Studio.icon(b.icon,colors.tint(b.iconColor),a.dp(b.size)),null,null,null);
        }
        a.background.setBackground(art.wall(colors,wallpaper));
        a.refreshTabs();a.styleDashboard();a.roadMap.updateStyle();
        if(colors.photo&&wallpaper==null)loadPhoto();
    }
    void dim(){
        a.prefs.edit().putInt("shade",colors.dim?0:1).apply();refresh();
    }
    void theme(int id){
        id=Palette.resolve(id);
        if(id==Palette.MIST||id==Palette.WING)a.prefs.edit().putBoolean("dashboard.expanded",false).apply();
        ++imageJob;a.prefs.edit().putInt("skin",id).remove("skin.accent").putBoolean("skin.photo",false).apply();
        refresh();a.go(0);
    }
    void accent(){
        String[] choices=new String[Palette.COLORS.length+1];choices[0]="随主题";
        System.arraycopy(Palette.LABELS,0,choices,1,Palette.LABELS.length);
        int selected=0;
        int set=a.prefs.getInt("skin.accent",0);
        for(int i=0;i<Palette.COLORS.length;i++)if(set==Palette.COLORS[i])selected=i+1;
        ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_list_item_single_choice,choices){
            @Override public View getView(int position,View item,ViewGroup parent){
                TextView label=(TextView)super.getView(position,item,parent);
                android.graphics.drawable.GradientDrawable swatch=new android.graphics.drawable.GradientDrawable();
                swatch.setColor(Palette.COLORS[position==0?colors.id:position-1]);swatch.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                swatch.setBounds(0,0,a.dp(22),a.dp(22));label.setCompoundDrawablePadding(a.dp(14));
                label.setCompoundDrawables(swatch,null,null,null);return label;
            }
        };
        new DriveDialog.Builder(a).setTitle("强调色").setSingleChoiceItems(adapter,selected,(d,i)->{
            d.dismiss();a.prefs.edit().putInt("skin.accent",i==0?0:Palette.COLORS[i-1]).apply();
            refresh();a.go(0);
        }).setNegativeButton("取消",null).show();
    }
    void custom(){
        String[] options=file.exists()?new String[]{"从相册选择图片","使用已保存图片","使用主题背景","删除壁纸副本"}:new String[]{"从相册选择图片","使用主题背景"};
        new DriveDialog.Builder(a).setTitle("自定义壁纸 · 仅在本机保存副本").setItems(options,(d,i)->{
            if(i==0){
                try{a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),PICK);}
                catch(RuntimeException e){a.tell("未找到图片选择器");}
                return;
            }
            if(i==3){imageJob++;wallpaper=null;io.execute(()->file.delete());}
            boolean use=i==1&&options.length==4;
            a.prefs.edit().putBoolean("skin.photo",use).apply();refresh();a.go(0);
        }).setNegativeButton("取消",null).show();
    }
    boolean result(int code,int status,Intent data){
        if(code!=PICK)return false;
        if(status!=Activity.RESULT_OK||data==null||data.getData()==null)return true;
        Uri uri=data.getData();if(!"content".equals(uri.getScheme())){a.tell("请选择本机可读取的图片");return true;}
        int ticket=++imageJob;
        a.tell("正在准备壁纸");
        io.execute(()->{
            File temp=null;
            try{
                Bitmap photo;
                if(Build.VERSION.SDK_INT>=28){
                    photo=ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(),uri),(decoder,info,source)->{
                        int w=info.getSize().getWidth(),h=info.getSize().getHeight();
                        if(w<=0||h<=0||w>40000||h>40000)throw new IllegalArgumentException();
                        float scale=Math.min(1f,Math.min(2560f/w,1920f/h));
                        decoder.setTargetSize(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
                }else{
                    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                    try(InputStream input=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(input,null,o);}
                    if(o.outWidth<1||o.outHeight<1)throw new IOException();
                    o.inJustDecodeBounds=false;o.inSampleSize=1;
                    while(o.outWidth/o.inSampleSize>2560||o.outHeight/o.inSampleSize>1920)o.inSampleSize*=2;
                    try(InputStream input=a.getContentResolver().openInputStream(uri)){photo=BitmapFactory.decodeStream(input,null,o);}
                }
                if(photo==null)throw new IOException();
                temp=File.createTempFile("wall-",".jpg",a.getNoBackupFilesDir());
                try(FileOutputStream output=new FileOutputStream(temp)){
                    if(!photo.compress(Bitmap.CompressFormat.JPEG,92,output))throw new IOException();
                }
                final File staged=temp;
                a.runOnUiThread(()->{
                    if(closed||ticket!=imageJob){staged.delete();return;}
                    if(!staged.renameTo(file)){staged.delete();a.tell("保存失败，未更换壁纸");return;}
                    wallpaper=photo;
                    a.prefs.edit().putBoolean("skin.photo",true).apply();refresh();
                    if(a.screen==10)a.go(0);
                });
            }catch(Exception|OutOfMemoryError fail){
                if(temp!=null)temp.delete();
                a.runOnUiThread(()->{if(!closed&&ticket==imageJob)a.tell("图片无法读取，请换一张照片");});
            }
        });
        return true;
    }
    void close(){evaClip.close();doomClip.close();art.close();closed=true;imageJob++;io.shutdownNow();}
    void rushSettings(){
        LinearLayout sheet=a.box(false,Main.PANEL,8);
        int[] value={rushShift,rushScale};
        for(int k=0;k<2;k++){
            final int index=k,min=k==0?20:80;
            LinearLayout row=a.box(true,0,0);a.add(sheet,row,0,42);
            String label=k==0?"变色车速  ":"车速字号  ",unit=k==0?" km/h":"%";
            TextView name=a.label(label+value[k]+unit,15,Main.WHITE);a.add(row,name,1,0);
            SeekBar slider=new SeekBar(a);slider.setMax(k==0?20:7);slider.setProgress((value[k]-min)/5);a.add(row,slider,1.2f,0);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar ignored){}
                public void onStopTrackingTouch(SeekBar ignored){}
                public void onProgressChanged(SeekBar bar,int pos,boolean user){
                    value[index]=min+5*pos;name.setText(label+value[index]+unit);
                }
            });
        }
        LinearLayout toggles=a.box(true,0,0);a.add(sheet,toggles,0,42);
        CheckBox zeros=new CheckBox(a),trails=new CheckBox(a);
        zeros.setText("前导零");zeros.setChecked(rushZeros);trails.setText("动态光轨");trails.setChecked(rushTrails);
        for(CheckBox cb:new CheckBox[]{zeros,trails}){cb.setTextColor(Main.WHITE);a.add(toggles,cb,1,0);}
        new DriveDialog.Builder(a).setTitle("极速光轨").setView(sheet).setNegativeButton("取消",null)
            .setPositiveButton("保存",(d,i)->{
                a.prefs.edit().putInt("rush.shift",value[0]).putInt("rush.scale",value[1])
                    .putBoolean("rush.zeros",zeros.isChecked()).putBoolean("rush.trails",trails.isChecked()).apply();
                refresh();a.go(10);
            }).show();
    }
    void evaOptions(){
        String[] items={"随车速切换","固定常态","固定暴走","切换车速 · "+evaShift+" km/h","预览两种形态"};
        new DriveDialog.Builder(a).setTitle("初号机 · 形态设置").setSingleChoiceItems(items,evaMode,(d,i)->{
            if(i==4){EvaDial.preview(a);return;}
            if(i==3){
                String[] values=new String[17];for(int k=0;k<17;k++)values[k]=(20+5*k)+" km/h";
                new DriveDialog.Builder(a).setTitle("切换车速").setSingleChoiceItems(values,(evaShift-20)/5,(x,k)->{
                    a.prefs.edit().putInt("eva.shift",20+5*k).apply();refresh();a.go(0);
                }).setNegativeButton("取消",null).show();return;
            }
            a.prefs.edit().putInt("eva.mode",i).apply();refresh();a.go(0);
        }).setNegativeButton("取消",null).show();
    }
    View gallery(){return new ThemeGallery(a,this);}
    void toggleMotion(){
        a.prefs.edit().putBoolean("skin.motion",!motion).apply();select();
        if(!motion)a.motion.finish();
    }
    void toggleTrail(){
        a.prefs.edit().putBoolean("skin.trail."+colors.id,!showTrail).apply();
        select();a.gauges.changed();a.track.invalidate();
    }
    void resetGallery(){
        new DriveDialog.Builder(a).setTitle("恢复默认主题")
            .setMessage("切换到"+Palette.NAMES[Palette.SPORT]+"，重置强调色、明暗、动效、轨迹和主题专属设置。已保存的壁纸会保留。")
            .setNegativeButton("取消",null).setPositiveButton("恢复默认",(dialog,id)->{
            android.content.SharedPreferences.Editor editor=a.prefs.edit().remove("eva.mode").remove("eva.shift").remove("skin.motion").remove("shade").remove("rush.shift").remove("rush.scale").remove("rush.zeros").remove("rush.trails");
            for(int index=0;index<Palette.NAMES.length;index++)editor.remove("skin.trail."+index);
            a.motion.reset(editor);theme(Palette.SPORT);
        }).show();
    }
}

/** Shared surface geometry, using dp coordinates. Rebuild paths only when bounds change. */
final class ThemeSurface extends Drawable {
    static final int PANEL=0,KEY=1,ROW=2,FEATURE=3;
    private final Palette p;
    private final int kind,fill,border;
    private final float density;
    private final Path body=new Path(),detail=new Path();
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect=new RectF();
    private final boolean primary,selected;
    private final float radius;
    private LinearGradient shader;
    private int opacity=255;
    private float w,h;
    ThemeSurface(Main host,int color,int edge,int rounding,int role){
        density=host.getResources().getDisplayMetrics().density;
        p=host.skins.colors;kind=role;fill=color;border=edge;
        primary=color==p.accent;
        selected=!primary&&(color&0xffffff)==(p.accent&0xffffff)&&Color.alpha(color)>0;
        radius=rounding;
    }
    private int wash(int color,int tint,float strength){
        return Palette.alpha(Palette.mix(color,tint,strength),Color.alpha(color));
    }
    @Override protected void onBoundsChange(Rect b){
        w=b.width()/density;h=b.height()/density;
        body.rewind();detail.rewind();shader=null;
        if(w<=2||h<=2)return;
        boolean sport=p.id==Palette.SPORT,rush=p.id==Palette.RUSH;
        boolean frame=kind==PANEL||kind==FEATURE;
        float t=.55f,r=w-t,d=h-t;
        float cut=Math.min(Math.min(w,h)*.2f,frame?10:kind==ROW?5:7);
        rect.set(t,t,r,d);
        if(p.id==Palette.WING){
            float round=Math.min(h*.48f,frame?23:kind==ROW?16:19);
            body.addRoundRect(rect,round,round,Path.Direction.CW);
            int from=primary?Palette.mix(fill,Color.WHITE,.24f):frame?Palette.mix(p.panel,p.accent,.09f):wash(fill,p.accent,.16f);
            shader=new LinearGradient(0,0,w*.65f,h,from,frame?p.base:fill,Shader.TileMode.CLAMP);
            return;
        }
        if(p.id==Palette.THUNDER){
            float bevel=Math.min(w*.09f,frame?14:cut);
            body.moveTo(t+bevel,t);body.lineTo(r,t);body.lineTo(r,d-bevel);
            body.lineTo(r-bevel,d);body.lineTo(t,d);body.lineTo(t,t+bevel);body.close();
            int start=primary?Palette.mix(fill,Color.WHITE,.58f):selected?Palette.alpha(p.accent,83):
                frame?Palette.mix(p.panel,p.accent,kind==FEATURE?.13f:.052f):wash(fill,p.accent,.13f);
            int end=primary?fill:selected?Palette.alpha(p.accent,26):frame?p.base:fill;
            shader=new LinearGradient(0,h,w,0,start,end,Shader.TileMode.CLAMP);
            if(w>48&&h>22&&(primary||selected||frame)){
                int n=kind==FEATURE?3:1;
                for(int i=0;i<n;i++){
                    detail.moveTo(r-10-i*5,t+2);detail.rLineTo(-4,8);
                }
                detail.moveTo(t+2,d-1);detail.rLineTo(Math.min(w*.27f,55),0);
            }
            return;
        }
        if(p.id==Palette.DUSK){
            float arc=duskRadius();
            body.addRoundRect(rect,arc,arc,Path.Direction.CW);
            int top,bottom;
            if(primary){
                top=Palette.mix(fill,0xfffff4df,.23f);bottom=fill;
            }else if(selected){
                top=Palette.alpha(p.accent,24);bottom=Palette.alpha(p.accent,76);
            }else if(frame){
                top=Palette.alpha(Palette.mix(p.base,0xff35253a,.45f),245);
                bottom=Palette.alpha(Palette.mix(p.panel,p.accent,p.dim?.045f:kind==FEATURE?.145f:.079f),246);
            }else if(Color.alpha(fill)>150&&(fill&0xffffff)!=0xffffff){
                top=fill;bottom=wash(fill,p.accent,.04f);
            }else{
                top=Palette.alpha(p.muted,15);bottom=Palette.alpha(p.accent,24);
            }
            shader=new LinearGradient(0,0,0,h,top,bottom,Shader.TileMode.CLAMP);
            if((kind==FEATURE||selected)&&w>52&&h>26){
                float span=Math.min(w*.19f,42);
                detail.moveTo(w/2-span,d-.8f);detail.rLineTo(2*span,0);
            }
            return;
        }
        if(p.id==Palette.MIST){
            float arc=Math.min(Math.min(w,h)*.44f,frame?17:Math.min(radius,13));
            body.addRoundRect(rect,arc,arc,Path.Direction.CW);
            int tone=primary?fill:selected?Palette.mix(p.base,p.accent,.21f):frame?p.panel:0xfffffdf8;
            if(!frame&&!selected&&!primary&&Color.alpha(fill)>180&&(fill&0xffffff)!=0xffffff)tone=fill;
            int end=kind==FEATURE?0xffdfd2c3:tone;
            shader=new LinearGradient(0,0,w,h,kind==FEATURE?0xfffaf5ed:tone,end,Shader.TileMode.CLAMP);
            return;
        }
        if(rush){
            float arc=Math.min(Math.min(w,h)*.44f,frame?18:Math.min(14,radius*.9f));
            body.addRoundRect(rect,arc,arc,Path.Direction.CW);
        }else if(sport){
            float skew=frame?cut*.6f:cut;
            body.moveTo(t+skew,t);body.lineTo(r,t);body.lineTo(r-skew,d);body.lineTo(t,d);body.close();
        }else{
            body.moveTo(t+cut,t);body.lineTo(r,t);body.lineTo(r,d-cut);
            body.lineTo(r-cut,d);body.lineTo(t,d);body.lineTo(t,t+cut);body.close();
        }
        int start=fill,end=fill;
        if(primary){
            end=Palette.mix(fill,Color.WHITE,sport?.21f:rush?.29f:.12f);
        }else if(frame&&Color.alpha(fill)>160){
            start=wash(fill,p.accent,p.dim?.025f:rush?.091f:sport?.046f:.054f);
            end=wash(fill,p.base,p.dim?.68f:.47f);
        }else if(selected){
            start=Palette.alpha(p.accent,Math.min(150,Color.alpha(fill)+35));
            end=Palette.alpha(p.accent,Math.max(15,Color.alpha(fill)-9));
        }else if((fill&0xffffff)==0xffffff){
            int a=Color.alpha(fill);
            start=Palette.alpha(Palette.mix(Color.WHITE,p.accent,rush?.33f:.14f),Math.min(65,a+(p.dim?0:7)));
            end=Palette.alpha(Color.WHITE,Math.max(4,a*2/3));
        }
        shader=new LinearGradient(0,0,rush?w*.42f:w,h,start,end,Shader.TileMode.CLAMP);
        if(w<62||h<26)return;
        if(rush){
            float span=Math.min(w*.44f,frame?112:52);
            if(frame||selected||primary){
                detail.moveTo((w-span)*.5f,t+.65f);detail.rLineTo(span,0);
            }
        }else if(sport){
            if(frame||primary||selected){
                float x=frame?cut*.6f:cut;
                detail.moveTo(t+x,t);detail.rLineTo(Math.min(w*.26f,54),0);
                if(frame&&w>=150){
                    for(int i=0;i<3;i++){
                        detail.moveTo(r-9-i*4,t+3);detail.rLineTo(-3,6);
                    }
                }
            }
        }else if(frame||primary||selected){
            float run=Math.min(15,w*.11f);
            detail.moveTo(t,t+cut+run*.46f);detail.lineTo(t,t+cut);detail.lineTo(t+cut,t);detail.rLineTo(run,0);
            detail.moveTo(r,d-cut-run*.46f);detail.lineTo(r,d-cut);detail.lineTo(r-cut,d);detail.rLineTo(-run,0);
        }
    }
    private float duskRadius(){
        return Math.min(Math.min(w,h)*.48f,kind==PANEL||kind==FEATURE?21f:Math.min(17f,radius+2));
    }
    private void line(Canvas c,Path path,int color,float size){
        ink.setStyle(Paint.Style.STROKE);ink.setStrokeWidth(size);ink.setColor(color);
        ink.setAlpha(Color.alpha(color)*opacity/255);c.drawPath(path,ink);
    }
    @Override public void draw(Canvas c){
        if(shader==null||opacity==0)return;
        Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(density,density);
        ink.setStyle(Paint.Style.FILL);ink.setColor(Color.WHITE);ink.setShader(shader);ink.setAlpha(opacity);
        c.drawPath(body,ink);ink.setShader(null);
        boolean frame=kind==PANEL||kind==FEATURE;
        int edge=border!=0?border:primary?Palette.alpha(Color.WHITE,81):
            selected?Palette.alpha(p.accent,137):frame?Palette.alpha(p.accent,p.dim?39:65):
            Palette.alpha(p.muted,p.id==Palette.RUSH?50:33);
        if(p.id==Palette.MIST)edge=primary?fill:selected?Palette.alpha(p.accent,145):0xffdcd1c4;
        if(p.id==Palette.DUSK){
            edge=Palette.alpha(p.accent,primary?178:selected?152:frame?72:38);
        }
        line(c,body,edge,p.id==Palette.DUSK?.65f:.8f);
        if(!detail.isEmpty()){
            int tone=primary?p.ink:p.accent;
            if(p.id==Palette.RUSH||p.id==Palette.DUSK){
                ink.setStrokeCap(Paint.Cap.ROUND);
                line(c,detail,Palette.alpha(tone,26),4);
            }
            line(c,detail,Palette.alpha(tone,primary?95:p.dim?110:185),p.id==Palette.SPORT?1.65f:1.35f);
            ink.setStrokeCap(Paint.Cap.BUTT);
        }
        c.restore();
    }
    void pressed(Canvas c,float amount){
        c.save();c.translate(getBounds().left,getBounds().top);c.scale(density,density);
        ink.setShader(null);ink.setStyle(Paint.Style.FILL);
        ink.setColor(Palette.alpha(primary?p.ink:p.accent,Math.round(amount*(primary?34:47))));
        c.drawPath(body,ink);c.restore();
    }
    @Override public void getOutline(Outline o){
        Rect b=getBounds();
        if(b.isEmpty()||body.isEmpty()){o.setEmpty();return;}
        if(p.id==Palette.DUSK){
            o.setRoundRect(b,duskRadius()*density);
        }else if(p.id==Palette.MIST){
            float arc=Math.min(Math.min(w,h)*.44f,kind==PANEL||kind==FEATURE?17:Math.min(radius,13));
            o.setRoundRect(b,arc*density);
        }else if(p.id==Palette.RUSH){
            float arc=Math.min(Math.min(w,h)*.44f,kind==PANEL||kind==FEATURE?18:Math.min(14,radius*.9f));
            o.setRoundRect(b,arc*density);
        }else{
            Path outline=new Path(body);Matrix scale=new Matrix();scale.setScale(density,density);
            scale.postTranslate(b.left,b.top);outline.transform(scale);
            if(Build.VERSION.SDK_INT>=30)o.setPath(outline);else o.setConvexPath(outline);
        }
        o.setAlpha(p.id==Palette.MIST?1f:Color.alpha(fill)/255f);
    }
    @Override public void setColorFilter(ColorFilter filter){ink.setColorFilter(filter);invalidateSelf();}
    @Override public void setAlpha(int value){opacity=value;invalidateSelf();}
    @Override public int getAlpha(){return opacity;}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
