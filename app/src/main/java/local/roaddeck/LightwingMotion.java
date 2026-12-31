package local.roaddeck;

/** Time-based dial dynamics. Only the ruler springs; the speed readout always targets the latest sample. */
final class LightwingMotion {
    static final int DOCK=512, MID=554;
    // Standard dashboard in 1024 x 600 coordinates. Keep the camera clear of
    // the left column and the right-hand map controls in either orientation.
    static final int MAP_LEFT=296, MAP_TOP=76, TOOL_X=944, SEARCH_Y=122;
    // PixelCopy includes the live SDK attribution and controls crossing the map boundary.
    // Fit that shared scene once, before layout, rather than stretching its pixels later.
    static final class Viewport {
        int left,top,width,height;
        void fit(int w,int h,int panel){
            width=w;height=h;
            if(panel>0){
                float scale=Math.min(w/1024f,h/(float)panel);
                width=Math.round(1024*scale);height=Math.round(panel*scale);
            }
            left=(w-width)/2;top=(h-height)/2;
        }
        int px(int x){return left+Math.round(width*x/1024f);}
        int py(int value){return top+y(value,height);}
    }
    static int mapHeight(int panel){return y(DOCK,panel)-y(MAP_TOP,panel);}
    static boolean mapFits(int w,int h,int panel){
        if(w<=0||h<=0||panel<=0)return false;
        // Both edges round independently on the phone and in the encoder.
        return Math.abs(w*(DOCK-MAP_TOP)*(double)panel-h*(1024-MAP_LEFT)*600d)
            <=2d*((DOCK-MAP_TOP)*panel+(1024-MAP_LEFT)*600);
    }
    static int cameraY(int i){return i==2?390:SEARCH_Y+(i+1)*66;}
    static int selectedTab(int page){return page==12?3:page==10?5:page;}
    static int cameraInset(int width,int safe,int edge){
        if(width<=safe||safe<=0)return safe;
        return Math.max(0,safe-(int)((long)(width-safe)*edge/(1024-edge)));
    }
    static float aspect(int w,int h){
        return Math.min(1.12f,Math.max(.68f,1024f*h/(w*600f)));
    }
    static int places(int speed){return speed>=100?3:speed>=10?2:1;}
    static float standardSize(int speed,float aspect){
        return Math.min(speed>=100?118:150,168f/(places(speed)*.56f*aspect));
    }
    static float speedSpan(int speed,float aspect){
        return speed<0?76*aspect:places(speed)*standardSize(speed,aspect)*.56f*aspect;
    }
    static float speedLeft(int speed,float aspect){
        return Math.max(65,177-(speedSpan(speed,aspect)+67*aspect)/2);
    }
    static float unitLeft(int speed,float aspect){
        return speedLeft(speed,aspect)+speedSpan(speed,aspect)+12*aspect;
    }
    static int move(int focus,int step){return Math.floorMod(focus+step,6);}
    static int page(int index){return index==3?12:index;}
    static double signedPower(AntStatus live,long now){
        if(live==null||live.cloud||live.magnitudeOnly||!live.fresh(now))return Double.NaN;
        if(live.state==2&&live.watts<=0||live.state==3&&live.watts>=0)return live.watts;
        return Double.NaN;
    }
    static int tab(int index){return 357+62*index;}
    static int y(int value,int h){return Math.round(value*h/600f);}
    static float clamp(double n){return (float)Math.min(1,Math.max(0,n));}
    // Phone and panel can draw the same sample twice. Only a new speed gain
    // feeds the trail. Hold it across 1 Hz GPS samples, then ease back to idle.
    float thrust,phase;
    private int observed=-1;
    private long drawn,rising;
    private float gain,from,peak;
    private static float smooth(float t){return t*t*(3-2*t);}
    void drive(int speed,double watts,long now,boolean enabled){
        long dt=now-drawn;
        int delta=speed-observed;
        boolean reset=!enabled||speed<=0||observed<0||dt<0||dt>2000||watts<0;
        observed=enabled?speed:-1;drawn=now;
        if(reset){
            thrust=phase=gain=from=peak=0;
            return;
        }
        long age=now-rising;
        thrust=(from+(peak-from)*smooth(clamp(age/150f)))*(1-smooth(clamp((age-840)/640f)));
        if(delta>0){
            gain=Math.min(9,delta+gain*(float)Math.exp(-age/550f));
            float load=Double.isFinite(watts)?clamp(watts/4500):0;
            from=thrust;
            // Keep a 1 km/h step visible after video compression, even without power data.
            peak=Math.max(thrust,clamp((float)Math.sqrt(gain/7f)+load*.22f));
            rising=now;
        }else if(delta<0){
            // Drop the tail on deceleration without flashing a regen indication.
            gain=0;from=thrust;peak=0;rising=now;
        }
        if(thrust>0)phase=(phase+Math.min(80,dt)*(.00072f+.00064f*thrust))%1f;
        else phase=0;
    }
    static float power(double watts){
        if(!Double.isFinite(watts))return .66f;
        return .66f+(watts<0?.34f*clamp(-watts/2000):-.66f*clamp(watts/5000));
    }
    int target=-1,previous=-1;
    float ruler=-1,roll=1;
    private boolean rapid;
    float digitOffset(float size){
        if(rapid||roll>=1)return 0;
        return Math.signum(target-previous)*size*.035f*(1-roll);
    }
    private float velocity;
    private long last,change;
    void update(int speed,long now,boolean enabled){
        boolean changed=speed!=target;
        if(changed){
            rapid=previous>=0&&previous!=target&&now-change<180;
            previous=target;target=speed;change=now;
        }
        if(!enabled||last>now||speed<0||ruler<0||previous<0){
            ruler=speed;velocity=0;previous=speed;
        }else if(now>last){
            // Time before this sample belongs to the old target. Advance that
            // spring even on sparse draws; start the new roll at this frame.
            int goal=changed?previous:target;
            float dt=Math.min(1f,(now-last)*.001f),d=ruler-goal,k=velocity+22*d;
            float decay=(float)Math.exp(-22*dt);
            ruler=goal+(d+k*dt)*decay;
            velocity=(velocity-22*k*dt)*decay;
            if(Math.abs(goal-ruler)<.01f&&Math.abs(velocity)<.3f){ruler=goal;velocity=0;}
        }
        last=now;
        float r=previous==target?1:clamp((now-change)/160f);
        roll=1-(1-r)*(1-r);
    }
    boolean settling(){return roll<1||ruler!=target||thrust>0||peak>0&&drawn==rising;}
}
