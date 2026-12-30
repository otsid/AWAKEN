package local.roaddeck;

public final class ReleasePolicyCheck {
    private static void test(boolean value){if(!value)throw new AssertionError();}
    public static void main(String[] args){
        test(ReleasePolicy.accepts("1.0.0","AWAKEN-1.0.0.apk","https://github.com/otsid/AWAKEN/releases/download/v1.0.0/AWAKEN-1.0.0.apk"));
        test(ReleasePolicy.newer("1.0.0","1.0.1"));
        String v="7.45.0",file="AWAKEN-7.45.0.apk";
        String url="https://github.com/otsid/AWAKEN/releases/download/v7.45.0/"+file;
        test(ReleasePolicy.accepts(v,file,url));
        test(ReleasePolicy.newer("7.9.9",v));
        test(ReleasePolicy.newer(v,"7.45.1"));
        test(ReleasePolicy.newer(v,"8.0.0"));
        test(!ReleasePolicy.newer(v,v)&&!ReleasePolicy.newer(v,"7.3.100"));
        for(String bad:new String[]{"",null,"v7.46.0","07.46.0","7.46","7.46.0-beta","7.46.0/../","99999999999.1.1"}){
            test(!ReleasePolicy.valid(bad)&&!ReleasePolicy.accepts(bad,file,url));
            test(!ReleasePolicy.newer(v,bad));
        }
        for(String bad:new String[]{url+"?redirect",url.replace("github.com","example.com"),
            url.replace("AWAKEN/","RoadDeck/"),url.replace("https:","http:"),url.replace("v7.","v8.")})
            test(!ReleasePolicy.accepts(v,file,bad));
        test(!ReleasePolicy.accepts(v,"RoadDeck.apk",url));
        CastMenu menu=new CastMenu();
        menu.enter(CastKeys.MAP,0,0,true);
        test(menu.size()==3&&menu.press(CastKeys.SET,10)==CastMenu.Command.DASHBOARD);
        menu.press(CastKeys.DOWN,20);
        test(menu.press(CastKeys.SET,30)==CastMenu.Command.SONG_PAGE);
        menu.press(CastKeys.DOWN,40);
        test(menu.press(CastKeys.SET,50)==CastMenu.Command.CAR_PAGE);
        menu.enter(CastKeys.MAP,0,60);
        test(menu.size()==5&&menu.press(CastKeys.SET,70)==CastMenu.Command.FULL);
        System.out.println("Public release URLs, versions and navigation menu passed");
    }
}
