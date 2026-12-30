package local.roaddeck;

import java.net.URL;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

public final class AmapWebCheck {
    private static final String KEY=String.join("",java.util.Collections.nCopies(32,"X"));
    private static final String ADDRESS="示例市 A&B+1号";
    private static final String GOOD="{\"formatted_address\":\"示例路\",\"location\":\"116.12345,39.12345\"}";
    private static final class Fake extends HttpsURLConnection {
        int status=200;
        String response;
        boolean closed,read;
        Fake(URL url){super(url);}
        public void connect(){}
        public void disconnect(){closed=true;}
        public boolean usingProxy(){return false;}
        public String getCipherSuite(){return null;}
        public Certificate[] getLocalCertificates(){return null;}
        public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode(){return status;}
        public InputStream getInputStream()throws IOException{
            read=true;
            if(response==null)throw new IOException(KEY);
            return new ByteArrayInputStream(response.getBytes(StandardCharsets.UTF_8));
        }
    }
    private static AmapWeb.Result fake(int status,String body){
        return fake(status,body,false);
    }
    private static AmapWeb.Result fake(int status,String body,boolean verify){
        Fake[] ref=new Fake[1];
        AmapWeb web=new AmapWeb(url->{
            assert ref[0]==null;
            String query=verify?"北京市北京站":ADDRESS;
            assert "https".equals(url.getProtocol())&&"restapi.amap.com".equals(url.getHost());
            assert "/v3/geocode/geo".equals(url.getPath());
            assert url.getQuery().equals("output=JSON&address="+java.net.URLEncoder.encode(query,"UTF-8")+"&key="+KEY);
            Fake c=new Fake(url);
            c.status=status;c.response=body;
            return ref[0]=c;
        });
        AmapWeb.Result result=verify?web.verify(KEY):web.lookup(KEY,ADDRESS);
        Fake c=ref[0];
        assert c.closed&&!c.getInstanceFollowRedirects()&&!c.getUseCaches();
        assert c.getConnectTimeout()>0&&c.getReadTimeout()>0;
        assert c.read==(status==200);
        if(result.error!=null)assert !result.error.contains(KEY)&&!result.error.contains(ADDRESS);
        return result;
    }
    private static AmapWeb.Result places(String data){
        return fake(200,"{\"status\":\"1\",\"infocode\":\"10000\",\"geocodes\":["+data+"]}");
    }
    public static void main(String[] args){
        AmapWeb never=new AmapWeb(url->{throw new AssertionError("Unexpected request");});
        assert !never.verify(null).verified;
        assert never.lookup(null,ADDRESS).error!=null;
        assert never.lookup(KEY+"&",ADDRESS).error!=null;
        assert never.lookup(KEY," ").error!=null;
        assert never.lookup(KEY,"a|b").error!=null;
        never.cancel();
        assert never.lookup(KEY,ADDRESS).error!=null;
        assert !never.verify(KEY).verified;
        String ok="{\"status\":\"1\",\"infocode\":\"10000\",\"geocodes\":[";
        assert fake(200,ok+GOOD+"]}",true).verified;
        assert fake(200,ok+"]}",true).verified;
        assert !fake(200,ok+"{}]}",true).verified;
        assert !fake(200,"{}",true).verified;
        assert !fake(200,null,true).verified;
        assert !fake(302,ok+GOOD+"]}",true).verified;
        assert !fake(429,"",true).verified;
        AmapWeb.Result result=places("null,{},"+GOOD);
        assert result.verified&&result.error==null&&result.places.length==1;
        AmapWeb.Place place=result.places[0];
        assert place.label.equals("示例路");
        String route=place.route(Directions.Mode.EBIKE);
        assert route.contains("&dlat=39.123450&dlon=116.123450&dev=0")&&route.contains("elebike");
        assert !route.contains(KEY)&&!route.contains("示例路");
        for(Directions.Mode mode:Directions.Mode.values()){
            String uri=place.navigate(mode);
            assert uri.contains("&lat=39.123450&lon=116.123450&dev=0");
            assert !uri.contains(KEY)&&!uri.contains("key=")&&!uri.contains(ADDRESS)&&!uri.contains(place.label);
            assert !uri.contains("slat=")&&!uri.contains("slon=");
            assert (mode==Directions.Mode.CAR)==uri.startsWith("androidamap://navi?");
        }
        assert places(String.join(",",java.util.Collections.nCopies(7,GOOD))).places.length==5;
        assert places("").error.contains("未找到");
        assert places(GOOD.replace("示例路",KEY)).error!=null;
        assert places(GOOD.replace("116.12345","181")).error!=null;
        assert places(GOOD.replace("39.12345","NaN")).error!=null;
        assert fake(302,GOOD).error!=null&&fake(429,"").error!=null;
        assert fake(200,null).error!=null&&fake(200,"{}").error!=null;
        char[] big=new char[65537];Arrays.fill(big,' ');
        assert fake(200,new String(big)).error.contains("过大");
        String[][] errors={{"10009","平台"},{"10001","无效"},{"10003","额度"},{"10005","白名单"},
            {"10007","签名"},{"10012","权限"},{"10021","受限"},{"99999","未能"}};
        for(String[] e:errors){
            String body="{\"status\":\"0\",\"infocode\":\""+e[0]+"\",\"info\":\""+KEY+ADDRESS+"\"}";
            assert fake(200,body).error.contains(e[1]);
            AmapWeb.Result denied=fake(200,body,true);
            assert !denied.verified&&denied.error.contains(e[1]);
        }
        System.out.println("AMap Web: single sample verification, service errors and address fixtures passed (offline)");
    }
}
