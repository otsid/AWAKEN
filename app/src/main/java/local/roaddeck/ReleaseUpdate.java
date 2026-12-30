package local.roaddeck;

import android.content.Intent;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONObject;

/** Manual, foreground-only check. The browser and Android handle download and installation. */
final class ReleaseUpdate {
    private boolean checking;
    void check(Main a,String installed){
        if(a.getPackageName().endsWith(".source")){a.tell("源码构建请从 GitHub 拉取源码后重新编译");return;}
        if(checking){a.tell("正在检查更新");return;}
        if(a.casting()||a.hub.riding()){a.tell("请停车并结束投屏后再检查更新");return;}
        checking=true;a.tell("正在检查 GitHub 发布版本");
        new Thread(()->{
            String found=null;
            try{found=latest();}catch(Exception unavailable){/* Do not display arbitrary server messages. */}
            final String version=found;
            a.timer.post(()->{
                checking=false;
                if(!a.visible||a.isFinishing()||a.isDestroyed()||a.casting()||a.hub.riding())return;
                if(version==null){a.tell("无法检查更新，请检查网络后重试");return;}
                if(version.isEmpty()){a.tell("暂未找到公开发布的安装包");return;}
                if(!ReleasePolicy.newer(installed,version)){a.tell("当前已是最新版本");return;}
                new DriveDialog.Builder(a).setTitle("发现新版本  "+version)
                    .setMessage("当前版本  "+installed+"\n\n下载后请在系统中确认安装。更新会保留应用数据，若签名不匹配请取消安装。")
                    .setPositiveButton("下载 APK",(d,i)->open(a,ReleasePolicy.download(version)))
                    .setNeutralButton("更新说明",(d,i)->open(a,ReleasePolicy.SITE+"/tag/v"+version))
                    .setNegativeButton("稍后",null).show();
            });
        },"awaken-release").start();
    }
    private static void open(Main a,String url){
        if(a.visible&&!a.casting()&&!a.hub.riding())a.open(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));
    }
    private static String latest()throws Exception{
        HttpURLConnection connection=(HttpURLConnection)new URL(ReleasePolicy.API).openConnection();
        connection.setConnectTimeout(7000);connection.setReadTimeout(8000);
        connection.setUseCaches(false);connection.setInstanceFollowRedirects(false);
        connection.setRequestProperty("Accept","application/vnd.github+json");
        connection.setRequestProperty("User-Agent","AWAKEN-release-check");
        try{
            int status=connection.getResponseCode();
            if(status==404)return "";
            if(status!=200)throw new IOException();
            try(InputStream in=connection.getInputStream()){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] buf=new byte[4096];
                for(int n;(n=in.read(buf))!=-1;){
                    if(out.size()+n>262144)throw new IOException();
                    out.write(buf,0,n);
                }
                JSONObject release=new JSONObject(out.toString("UTF-8"));
                if(release.getBoolean("draft")||release.getBoolean("prerelease"))return "";
                String tag=release.getString("tag_name");
                if(!tag.startsWith("v"))return "";
                String version=tag.substring(1);
                JSONArray files=release.getJSONArray("assets");
                for(int i=0;i<files.length();i++){
                    JSONObject file=files.getJSONObject(i);
                    if("uploaded".equals(file.optString("state"))&&file.optLong("size")>0
                        &&ReleasePolicy.accepts(version,file.optString("name"),file.optString("browser_download_url")))
                        return version;
                }
                return "";
            }
        }finally{connection.disconnect();}
    }
}
