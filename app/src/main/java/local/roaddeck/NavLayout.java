package local.roaddeck;

/** Pixel bounds shared by the drawing, accessibility targets and compact-window tests. */
final class NavLayout {
    static final int SEARCH=0,PROVIDER=1,MODE=2,PARK=3,FUEL=4,CHARGE=5,REST=6,
        MAP=7,GUIDE=8,HOME=9,WORK=10,TRIP=11,COUNT=12;
    static final class Box {
        int x,y,w,h;
        void set(int left,int top,int width,int height){x=left;y=top;w=width;h=height;}
        int right(){return x+w;}
        int bottom(){return y+h;}
        float cx(){return x+w*.5f;}
        float cy(){return y+h*.5f;}
    }
    final Box[] keys=new Box[COUNT];
    final Box nearby=new Box(),hero=new Box(),cue=new Box();
    final int width,height,gap;
    final float density;
    final boolean stacked;
    NavLayout(int w,int h,float dp){
        density=dp;width=w;
        for(int i=0;i<COUNT;i++)keys[i]=new Box();
        stacked=w<Math.round(550*dp);
        int g=gap=Math.max(2,Math.round(Math.min(10*dp,Math.min(w*.014f,h*.036f))));
        int left=stacked?w:Math.round((w-2*g)*.505f);
        int x=stacked?0:left+2*g;
        int right=w-x;
        int controls=Math.max(h,Math.round(192*dp)+3*g);
        if(stacked)controls=Math.round(240*dp)+3*g;
        int room=controls-3*g;
        int search=Math.round(room*.252f),pick=Math.round(room*.218f),tools=Math.round(room*.222f);
        keys[SEARCH].set(x,0,right,search);
        pair(PROVIDER,x,search+g,right,pick);
        int top=keys[MODE].bottom()+g,bottom=controls-tools;
        nearby.set(x,top,right,bottom-g-top);
        for(int i=0;i<4;i++)keys[PARK+i].set(x+i*right/4,top,(i+1)*right/4-i*right/4,nearby.h);
        pair(MAP,x,bottom,right,tools);
        int shortcuts=stacked?Math.round(52*dp):tools;
        int start=stacked?controls+g:0;
        if(stacked)pair(HOME,0,start,left,shortcuts);
        else pair(HOME,0,bottom,left,shortcuts);
        int heroTop=stacked?start+shortcuts+g:0;
        int heroHeight=stacked?Math.max(h-heroTop,Math.round(Math.min(left*.6f,225*dp))):bottom-g;
        hero.set(0,heroTop,left,heroHeight);
        height=stacked?hero.bottom():controls;
        int tripTop=heroTop+Math.round(heroHeight*.69f);
        keys[TRIP].set(0,tripTop,Math.round(left*.49f),hero.bottom()-tripTop);
        int guideX=Math.round(left*.49f);
        cue.set(guideX,heroTop+g,left-guideX-g,heroHeight-2*g);
    }
    private void pair(int first,int x,int y,int w,int h){
        int size=(w-gap)/2;
        keys[first].set(x,y,size,h);keys[first+1].set(x+size+gap,y,w-gap-size,h);
    }
}
