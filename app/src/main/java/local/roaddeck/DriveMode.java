package local.roaddeck;

/** Display aliases for reported levels only. Never derive a gear from speed or RPM. */
final class DriveMode {
    static final DriveMode ECO=new DriveMode("ECO",0xff31e884),
        STREET=new DriveMode("STREET",0xffffda21), SPORT=new DriveMode("SPORT",0xffe00020),
        R=new DriveMode("R",0xffff8214), MISSING=new DriveMode("—",0xffa7b5c4);
    private static final DriveMode[] levels=new DriveMode[255];
    static {
        levels[1]=ECO;levels[2]=STREET;levels[3]=SPORT;
    }
    private final String label;
    final int color;
    private DriveMode(String label,int color){this.label=label;this.color=color;}
    String name(){return label;}
    // The diagnostic table keeps its missing-value marker. Dials also release
    // the badge's layout space and touch target when the reading disappears.
    static DriveMode dashboard(DriveMode value){return value==MISSING?null:value;}
    // Called on the main thread. Keep identity stable between dashboard refreshes.
    static DriveMode level(int n){
        if(n<=0||n>=levels.length)return MISSING;
        if(levels[n]==null)levels[n]=new DriveMode(Integer.toString(n),0xff79d9ff);
        return levels[n];
    }
    static DriveMode from(String gear){
        if(gear==null)return null;
        switch(gear){
            case "D1":return level(1);
            case "D2":return level(2);
            case "D3":return level(3);
            case "R":return R;
            default:return null;
        }
    }
    // Full-screen themes have a 1584 x 720 design grid; only the badge moves with the layout.
    static float mistX(float level){return 435+35*level;}
    static float mistCenter(float level){return 320+19*level;}
    static float mistSpeedWidth(float level){return 211+30*level;}
    static float thunderX(float level){return 988-91*level;}
    static float thunderY(float level){return 327-102*level;}
    static float thunderCenter(float level){return 720-96*level;}
    static final int THUNDER_MAX=476;
    // Right of the digits, before the Rush logo or the guidance card.
    static float rushX(boolean standard,boolean guide){
        return standard?(guide?202:247):(guide?212:314);
    }
    static float evaWidth(float panel,float u){
        return Math.min(panel*.32f,Math.max(60*u,panel*.24f));
    }
    /** Pixel bounds relative to the live dial, excluding the optional battery sidebar. */
    static final class Slot {
        int x,y,w,h;
        private void place(float left,float top,float width,float height){
            x=Math.round(left);y=Math.round(top);
            w=Math.max(1,Math.round(width));h=Math.max(1,Math.round(height));
        }
        void layout(int id,boolean expanded,boolean guide,float width,float height,int inset){
            float sx=width/(expanded?704:456),sy=height/(expanded?151:200);
            switch(id){
                case Palette.SPORT:
                    float edge=expanded?(guide?482:704)*.618f:guide?139:261;
                    place((edge+8)*sx,3*sy,(expanded?90:guide?62:78)*sx,21*sy);
                    break;
                case Palette.RUSH:
                    place(rushX(!expanded,guide)*sx,18*sy,(expanded?92:guide?64:76)*sx,29*sy);
                    break;
                case Palette.EVA:
                    float panel=width*(expanded?.309f:.48f);
                    float u=Math.min(height/207,panel/196);
                    float badge=evaWidth(panel,u);
                    place(panel-5*u-badge,height*.315f,badge,height*.165f);
                    break;
                case Palette.DOOM:
                    boolean home=!expanded&&!guide;
                    float span=width*(guide?(expanded?482f/704:274f/456):1);
                    float area=height*(!expanded&&guide?.685f:1);
                    float dial=home?area:Math.min(area,span/2.5f);
                    float dx=span/2128,dy=dial/592;
                    // Same origin and portrait clearance as DoomDial.reading().
                    float shift=Math.max(0,inset-(home?35:50)*dx);
                    place(shift+(home?453:540)*dx,(area-dial)/2+(home?150:172)*dy,
                        (home?254:298)*dx,(home?92:106)*dy);
                    break;
                case Palette.DUSK:
                    float scale=Math.min(width/354,height/200);
                    place(width/2-9*scale,height/2+22*scale,59*scale,23*scale);
                    break;
                default:
                    // The custom photo versions of Mist and Thunder use the generic gauge.
                    if(expanded){
                        float r=88*Math.min(width/510,height/190);
                        place(width/2-.39f*r,height*.531f-.66f*r,.78f*r,.23f*r);
                    }else place(138*width/416,25*height/168,46*width/416,23*height/168);
            }
        }
    }
}
