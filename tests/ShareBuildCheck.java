package local.roaddeck;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/** Run against the actual staged class directory before creating any share APK. */
public final class ShareBuildCheck {
    public static void main(String[] args)throws Exception{
        assert RoadDeckLocal.BATTERY_SECRET.isEmpty()&&RoadDeckLocal.TIRE_SECRET.isEmpty();
        assert !new VehicleLoginProvider().available();
        try{
            Class.forName("local.roaddeck.NbCrypto",false,ShareBuildCheck.class.getClassLoader());
            throw new AssertionError("private login class in share build");
        }catch(ClassNotFoundException expected){}
        for(String tag:new String[]{"arm64","universal","public","invalid","arm64x",""}){
            boolean known=tag.equals("arm64")||tag.equals("universal")||tag.equals("public");
            try{
                AppEdition read=AppEdition.read(new ByteArrayInputStream(tag.getBytes(StandardCharsets.US_ASCII)));
                assert known&&read==(tag.equals("arm64")?AppEdition.ARM64:tag.equals("public")?AppEdition.PUBLIC:AppEdition.UNIVERSAL);
            }catch(java.io.IOException invalid){assert !known;}
        }
        assert AppEdition.mapState(true,MapAccess.Source.OFF).contains("待启用");
        assert AppEdition.mapState(false,MapAccess.Source.OFF).contains("手动配置");
        assert AppEdition.mapState(true,MapAccess.Source.PERSONAL).contains("个人");
        assert AppEdition.mapState(true,MapAccess.Source.BUNDLED).contains("已启用内置");
        assert AppEdition.cloud(false,false).startsWith("未提供");
        assert !AppEdition.cloud(true,false).contains("胎压");
        assert AppEdition.cloud(false,true).equals("仅胎压");
        for(boolean battery:new boolean[]{false,true})for(boolean tire:new boolean[]{false,true}){
            String settings=AppEdition.cloudSettings(battery,tire);
            assert settings.contains("电量")==battery;
            assert settings.contains("胎压")==tire;
            assert settings.contains("本机")==(!battery&&!tire);
        }
        System.out.println("Share edition, disabled private services and map states passed");
    }
}
