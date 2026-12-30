package local.roaddeck;

import android.app.Dialog;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.Locale;

/** Wide and compact cockpit. The two transparent character layers are user-provided. */
final class EvaDial {
    private final Main a;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final Path path=new Path();
    private final RectF dest=new RectF();
    private static final int WHITE=0xfffaf8ff, MUTED=0xffc7bfdc;
    private static final double TAU=2*Math.PI;
    private int hot,cool;
    private float u;
    private boolean burst;
    private final EvaTransition timeline=new EvaTransition();
    private Bitmap shown;
    private final Paint filter=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private float progress;
    private boolean cinematic;
    boolean animating(){return timeline.running();}
    void resetTransition(){shown=null;timeline.reset();}
    private Canvas c;
    private String km="—",clock="—",velocity="—";
    private long lastSeconds=-2,lastMetres=-1;
    private int lastSpeed=-2;
    private static final Bitmap[] frames=new Bitmap[2];
    EvaDial(Main owner){a=owner;}
    private Bitmap frame(boolean bright){
        int i=bright?1:0;
        if(frames[i]==null)frames[i]=SourceArt.render("eva",i);
        return frames[i];
    }
    private void fill(int color){
        paint.setStyle(Paint.Style.FILL);paint.setShader(null);paint.setColor(color);
    }
    private int tint(int col,int opacity){return Palette.alpha(col,opacity);}
    private void line(float x,float y,float x1,float y1,float size,int col){
        fill(col);paint.setStrokeWidth(size);c.drawLine(x,y,x1,y1,paint);
    }
    private void dot(float x,float y,float r,int col){fill(col);c.drawCircle(x,y,r,paint);}
    private void glow(float x,float y,float radius,int color){
        fill(WHITE);paint.setShader(new RadialGradient(x,y,radius,color,tint(color,0),Shader.TileMode.CLAMP));
        c.drawCircle(x,y,radius,paint);
    }
    private void slash(float x,float y,float w,float h,int color){
        path.reset();path.moveTo(x,y+h);path.lineTo(x+h*.37f,y);path.lineTo(x+w+h*.37f,y);path.lineTo(x+w,y+h);
        path.close();fill(color);c.drawPath(path,paint);
    }
    private void text(String value,float x,float y,float size,float limit,int color,int role){
        if(limit<=0)return;
        fill(color);paint.setTextSize(size*u);paint.setTypeface(ThemeType.face(Palette.EVA,role));
        paint.setLetterSpacing(role==2?-.028f:.008f);
        float span=paint.measureText(value);
        if(span>limit)paint.setTextSize(size*u*limit/span);
        c.drawText(value,x,y-(paint.ascent()+paint.descent())*.5f,paint);
    }
    private void plate(float x,float y,float w,float h,int rim){
        float k=Math.min(10*u,h*.18f);
        path.reset();path.moveTo(x+k,y);path.lineTo(x+w,y);path.lineTo(x+w,y+h-k);
        path.lineTo(x+w-k,y+h);path.lineTo(x,y+h);path.lineTo(x,y+k);path.close();
        fill(WHITE);paint.setShader(new LinearGradient(x,y,x+w,y+h,burst?0xff362030:0xff2c2544,0xff151323,Shader.TileMode.CLAMP));
        c.drawPath(path,paint);
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.75f*u);
        paint.setColor(tint(rim,115));c.drawPath(path,paint);
        path.reset();path.moveTo(x,y+k*1.7f);path.lineTo(x,y+k);path.lineTo(x+k,y);path.lineTo(x+w*.25f,y);
        paint.setColor(rim);paint.setStrokeWidth(1.9f*u);c.drawPath(path,paint);
    }
    private void stage(float l,float w,float h,float phase,boolean move){
        c.save();c.clipRect(l,0,l+w,h);
        float x=l+w*.5f,y=h*.53f;
        float r=Math.min(w*.45f,h*.46f);
        for(int i=0;i<10;i++){
            float dx=l+w*(.13f+.085f*i);
            line(dx,0,dx-h*.41f,h,Math.max(1,u*.65f),tint(cool,40));
        }
        slash(l+w*.08f,-2,w*.34f,h+4,tint(cool,78));
        slash(l+w*.02f,-2,w*.027f,h+4,tint(cool,112));
        fill(WHITE);paint.setShader(new LinearGradient(x,y-r,x,y+r,EvaTransition.mix(0xffc0aaff,0xffffa056,EvaTransition.range(progress,.32f,.74f)),EvaTransition.mix(0xff58319a,0xff7d233c,EvaTransition.range(progress,.32f,.74f)),Shader.TileMode.CLAMP));
        c.drawCircle(x,y,r,paint);
        for(int j=-10;j<=10;j++)for(int i=-10;i<=10;i++){
            if(i*i+j*j<101)dot(x+i*r*.095f,y+j*r*.095f,r*(.011f-i*.00044f),0x5844295c);
        }
        for(int j=0;j<3;j++){
            path.reset();
            for(int i=0;i<8;i++){
                double ang=(i+.5)*TAU/8;
                float px=x+(float)Math.cos(ang)*r*(1.11f+.065f*j);
                float py=y+(float)Math.sin(ang)*r*(1.11f+.065f*j);
                if(i==0)path.moveTo(px,py);else path.lineTo(px,py);
            }
            path.close();fill(tint(j==0?hot:cool,j==0?152:83));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(u*(j==0?1:.67f));
            c.drawPath(path,paint);
        }
        for(int i=0;i<24;i++){
            float f=((i*37)%61)/61f;
            float py=h*((i*.618f+phase*.16f)%1);
            float px=l+w*(i%2==0?.02f+.21f*f:.78f+.21f*f);
            line(px,py,px+u*(i%3==0?13:5),py-3*u,u*(i%4==0?1.4f:.65f),tint(i%3==0?hot:cool,148));
        }
        float drift=move?(.5f+.5f*(float)Math.sin(TAU*phase))*h*.012f:0;
        Bitmap pose=shown!=null?shown:frame(progress>=.5f);
        c.save();c.translate(l,0);energyFx(w,h,false);c.restore();
        if(pose!=null){
            float scale=Math.min(w*.99f/pose.getWidth(),h*(shown==null?1.08f:1.04f)/pose.getHeight());
            float width=pose.getWidth()*scale,height=pose.getHeight()*scale;
            float top=Math.max(0,h-height)+drift;
            float shift=w*.023f*a.motion.depth();
            dest.set(x-width/2+shift,top,x+width/2+shift,top+height);
            c.drawBitmap(pose,null,dest,filter);
        }
        c.save();c.translate(l,0);energyFx(w,h,true);c.restore();
        c.restore();
    }
    // Energy stays inside the artwork clip. The ring travels behind the
    // armor and the small sparks travel in front, without a screen flash.
    private void energyFx(float w,float h,boolean front){
        float p=progress;
        if(p<=.28f||p>=.915f)return;
        float x=w*.49f,y=h*.50f,unit=Math.min(w,h);
        float intensity=cinematic?1f:.62f;
        if(!front){
            for(int k=0;k<2;k++){
                float t=(p-.43f-k*.072f)/.32f;
                if(t<=0||t>=1)continue;
                float radius=unit*(.14f+.56f*t*(2-t));
                float power=(1-t)*intensity;
                fill(tint(0xff8748ff,(int)(102*power)));
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(unit*.038f);
                c.drawCircle(x,y,radius,paint);
                paint.setStrokeWidth(Math.max(1,unit*.006f));
                paint.setColor(tint(0xffffe6ff,(int)(250*power)));
                c.drawCircle(x,y,radius,paint);
            }
            return;
        }
        for(int k=0;k<44;k++){
            float t=(p-.29f-(k*37%43)*.008f)/.28f;
            if(t<=0||t>=1)continue;
            double theta=k*2.399963;
            float dx=(float)Math.cos(theta),dy=(float)Math.sin(theta);
            float r=unit*(.075f+t*(.25f+.044f*(k%7)));
            float px=x+dx*r,py=y+dy*r+unit*.08f*t*t;
            float len=unit*(.013f+.013f*(k%4))*(1-t*.52f);
            int alpha=(int)(225*intensity*Math.sin(Math.PI*t));
            line(px,py,px+dx*len,py+dy*len,Math.max(1,unit*.005f),tint(k%3==0?0xfffff3a3:0xffff882a,alpha));
        }
    }
    private void read(int speed,long time,RideWindow history){
        long metres=Math.round(a.meters/10.0);
        if(metres!=lastMetres){lastMetres=metres;km=String.format(Locale.ROOT,"%.2f",metres/100.0);}
        if(speed!=lastSpeed){lastSpeed=speed;velocity=speed<0?"—":Integer.toString(speed);}
        long seconds=history==null?-1:history.elapsed(time);
        if(seconds!=lastSeconds){
            lastSeconds=seconds;
            clock=seconds<0?"—":seconds<3600?String.format(Locale.ROOT,"%02d:%02d",seconds/60,seconds%60)
              :String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
        }
    }
    // Only the instrument background changes. The character and the reading stay unobstructed.
    private void honeycomb(float width,float h,float fraction,float blend){
        float radius=Math.min(h/12f,width/10f);
        if(radius<1)return;
        c.save();c.clipRect(0,0,width,h);
        float dx=radius*1.5f,dy=radius*1.73205f;
        fill(cool);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,radius*.053f));
        path.rewind();
        for(int i=0;i<6;i++){
            float x=radius*.91f*(float)Math.cos(i*TAU/6),y=radius*.91f*(float)Math.sin(i*TAU/6);
            if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
        }
        path.close();
        float front=width*(.05f+fraction*.9f);
        for(int i=0;i*dx<width+radius;i++){
            float x=i*dx;
            float light=Math.max(0,1-Math.abs(x-front)/(width*.19f));
            int opacity=(int)(25+blend*27+light*56);
            paint.setColor(tint(EvaTransition.mix(cool,hot,light),opacity));
            for(float y=(i%2)*dy*.5f;y<h+radius;y+=dy){
                c.save();c.translate(x,y);c.drawPath(path,paint);c.restore();
            }
        }
        c.restore();
    }
    private final int[] origin=new int[2];
    private void speedPanel(View view,float w,float h,float fraction,boolean sample){
        float left=7*u,room=w-left-5*u;
        // Keep the honeycomb full bleed. Only readings crossing the lens need to move.
        float numberLeft=left,tripLeft=left;
        if(!sample&&!a.dialCamera.isEmpty()){
            view.getLocationInWindow(origin);
            float safe=ShellPolicy.cameraGap(a.dialCamera.right,origin[0]);
            float edge=a.dialCamera.bottom-origin[1];
            if(edge>h*.2f)numberLeft=Math.max(left,safe);
            if(edge>h*.74f)tripLeft=Math.max(left,safe);
        }
        for(int i=0;i<3;i++)slash(left+7*i*u,h*.056f,5*u,10*u,i==2?hot:cool);
        text("EVA / 01",left+29*u,h*.083f,12,room*.45f,WHITE,1);
        text(burst?"暴走":"常态",left+room-32*u,h*.083f,11,32*u,hot,1);
        float cell=(room-3*u)/22;
        for(int i=0;i<22;i++)slash(left+i*cell,h*.159f,cell*.76f,8*u,
            i<EvaMode.bars(fraction)?hot:i>18?tint(cool,113):0xff39354e);
        String value=sample?"68":velocity;
        boolean badge=!sample&&a.lastGear!=null;
        float modeWidth=DriveMode.evaWidth(w,u);
        float max=Math.max(1,w-numberLeft-(badge?modeWidth+19*u:43*u));
        fill(WHITE);paint.setTypeface(ThemeType.face(Palette.EVA,2));paint.setLetterSpacing(-.028f);
        paint.setTextSize(h*.53f);
        float measured=paint.measureText(value);
        float size=h*.53f*Math.min(1,max/Math.max(1,measured));
        paint.setTextSize(size);
        float len=paint.measureText(value);
        float y=h*.47f-(paint.ascent()+paint.descent())*.5f;
        c.save();c.translate(numberLeft+5*u,y);c.skew(-.09f,0);
        paint.setColor(tint(cool,209));c.drawText(value,0,3*u,paint);
        paint.setColor(WHITE);c.drawText(value,0,0,paint);c.restore();
        text("km/h",badge?w-5*u-modeWidth/2-15*u:Math.min(w-34*u,numberLeft+len+10*u),h*.62f,12,32*u,hot,1);
        line(left,h*.733f,w-6*u,h*.733f,.8f*u,0xff4a405e);
        float half=(w-tripLeft-5*u)*.5f;
        for(int j=0;j<2;j++){
            float ox=tripLeft+j*half;
            if(j==1)line(ox-6*u,h*.79f,ox-6*u,h*.96f,.65f*u,0xff4a405e);
            text(j==0?"本次里程":"行程用时",ox,h*.80f,10.8f,half-8*u,MUTED,0);
            String n=sample?(j==0?"12.68":"24:16"):(j==0?km:clock);
            text(n,ox,h*.921f,21,half-(j==0?24:5)*u,WHITE,1);
            if(j==0)text("km",ox+paint.measureText(n)+3*u,h*.937f,9,18*u,hot,1);
        }
    }
    private void energy(float x,float w,float h,boolean sample){
        BatteryReadout b=sample?BatteryReadout.EMPTY:a.vehicle.instrumentBattery();
        int charge=sample?78:b.percent;
        float space=6*u,step=(h-space*2)/3,rh=step-space,px=11*u;
        for(int i=0;i<3;i++){
            float y=space+i*step;
            plate(x,y,w,rh,i==0?hot:cool);
            text("0"+(i+1),x+w-23*u,y+rh*.21f,8,18*u,0xffada1cd,1);
            if(i==0){
                text("车辆电量",x+px,y+rh*.28f,11,w-43*u,MUTED,0);
                String soc=charge<0?"—":Integer.toString(charge);
                text(soc,x+px,y+rh*.687f,30,w*.36f,WHITE,1);
                text("%",x+px+paint.measureText(soc)+2*u,y+rh*.735f,11,14*u,hot,1);
                float stride=w*.435f/12;
                for(int k=0;k<12;k++)slash(x+w*.495f+stride*k,y+rh*.575f,stride*.71f,rh*.225f,
                    charge>0&&k*100<12*charge?hot:0xff49425d);
            }else{
                line(x+w*.49f,y+rh*.25f,x+w*.49f,y+rh*.8f,.6f*u,0xff564b70);
                for(int j=0;j<2;j++){
                    float ox=x+px+w*.48f*j;
                    boolean front=j==0;
                    String name=i==1?(front?(sample?"电压":b.middleLabel):(sample?"功率":b.lastLabel)):(front?"前轮胎压":"后轮胎压");
                    String unit=i==1?(front?(sample?"V":b.middleUnit):(sample?"kW":b.lastUnit)):"bar";
                    String n=i==1?(sample?(front?"76.4":"1.80"):front?b.middle:b.cloud?b.last:b.live.powerNumber(false)):sample?(front?"2.3":"2.2"):a.vehicle.instrumentPressure(front);
                    if(!sample&&i==2&&a.vehicle.manualPressure())name=front?"手录前轮":"手录后轮";
                    text(name,ox,y+rh*.33f,10.7f,w*.345f,MUTED,0);
                    if("—".equals(n))unit="";
                    text(n,ox,y+rh*.695f,21,w*.47f-px-(unit.isEmpty()?0:22*u),WHITE,1);
                    text(unit,ox+paint.measureText(n)+3*u,y+rh*.738f,9.6f,18*u,cool,1);
                }
            }
        }
    }
    void draw(View view,Canvas canvas,int width,int height,int speed,float part,long now,boolean animate,
              boolean standard,boolean guide,Palette theme,RideWindow history,int preview){
        if(width<1||height<1)return;
        c=canvas;boolean sample=preview>=0;
        if(!sample)read(speed,now,history);
        int mode=sample?preview:a.skins.evaMode;
        burst=EvaMode.burst(mode,burst,speed,a.skins.evaShift);
        cinematic=sample&&animate;
        progress=timeline.frame(now,burst,animate&&!guide,cinematic);
        float blend=EvaTransition.range(progress,.28f,.72f);
        hot=EvaTransition.mix(theme.accent,0xffffaa48,blend);
        cool=EvaTransition.mix(0xffab92ff,0xffff7752,blend);
        float w=width,h=height;
        boolean move=animate&&!theme.dim&&(sample||speed<=0);
        float phase=move?(now%6000)/6000f:.25f;
        float sw=w*(standard?.48f:.309f);
        u=Math.min(h/207f,sw/196f);
        c.save();c.clipRect(0,0,w,h);
        fill(WHITE);paint.setShader(new LinearGradient(0,0,0,h,EvaTransition.mix(0xff151227,0xff21121f,blend),0xff0b0a14,Shader.TileMode.CLAMP));
        c.drawRect(0,0,w,h,paint);
        if(!guide&&view!=null){
            Bitmap next=a.skins.evaClip.at(EvaTransition.pose(progress),view);
            if(next!=null||!timeline.running())shown=next;
        }
        if(!guide)stage(sw,w*(standard?.52f:.39f),h,phase,move);
        honeycomb(sw,h,part,blend);
        speedPanel(view,sw,h,part,sample);
        if(!standard)energy(w*.706f,w*.286f,h,sample);
        c.restore();c=null;
    }
    static void preview(Main a){
        Dialog d=new Dialog(a,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        Window window=d.getWindow();window.setBackgroundDrawable(new ColorDrawable(0xff100e1d));
        window.getDecorView().setSystemUiVisibility(5894);
        LinearLayout root=a.box(false,0,0);root.setPadding(a.dp(28),a.dp(5),a.dp(24),a.dp(9));
        LinearLayout row=a.box(true,0,0);a.add(root,row,0,46);
        TextView title=a.label("初号机  /  示例数据",16,Main.WHITE);a.add(row,title,1,0);
        int[] choice={1};
        EvaDial demo=new EvaDial(a);Palette palette=new Palette(Palette.EVA,0,false,false);
        View scene=new View(a){
            @Override protected void onDraw(Canvas canvas){
                boolean enabled=PressFeedback.themed(this);
                demo.draw(this,canvas,getWidth(),getHeight(),68,68f/160,SystemClock.elapsedRealtime(),enabled,false,false,palette,null,choice[0]);
                if(enabled&&demo.animating())postInvalidateDelayed(24);
                else if(enabled)postInvalidateDelayed(95);
            }
        };
        d.setOnDismissListener(dialog->{a.skins.evaClip.detach(scene);demo.resetTransition();});
        TextView toggle=a.button("播放觉醒",0x24ffc68a,Main.MINT,v->{
            choice[0]=choice[0]==1?2:1;((TextView)v).setText(choice[0]==1?"播放觉醒":"恢复常态");scene.invalidate();
        });
        if(!a.motion.themes()||!android.animation.ValueAnimator.areAnimatorsEnabled()){
            title.setText("初号机 · 示例数据 · 动效已关闭");
        }
        a.add(row,toggle,0,112);
        a.add(row,a.button("应用主题",Main.MINT,Main.INK,v->{d.dismiss();a.skins.theme(Palette.EVA);}),0,102);
        a.add(row,a.button("关闭",0x18ffffff,Main.WHITE,v->d.dismiss()),0,76);
        a.add(root,scene,1,0);d.setContentView(root);window.setLayout(-1,-1);d.show();
    }
}
