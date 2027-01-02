package local.roaddeck;

public final class MessagePreviewCheck {
    public static void main(String[] args){
        String sms="example.sms";
        assert "短信".equals(MessagePreview.source(sms,sms));
        assert MessagePreview.source(sms,null)==null;
        assert "微信".equals(MessagePreview.source("com.tencent.mm",sms));
        assert "QQ".equals(MessagePreview.source("com.tencent.mobileqq",sms));
        assert "TIM".equals(MessagePreview.source("com.tencent.tim",sms));
        assert "企业微信".equals(MessagePreview.source("com.tencent.wework",sms));
        for(String other:new String[]{null,"","com.tencent.mm.other","com.autonavi.minimap","com.tencent.qqmusic"})
            assert MessagePreview.source(other,sms)==null;
        assert MessagePreview.eligible(null,false,false,false,0);
        assert MessagePreview.eligible("msg",false,false,false,9999);
        assert !MessagePreview.eligible("msg",false,false,false,10000);
        assert !MessagePreview.eligible("msg",false,false,false,-1);
        assert !MessagePreview.eligible("msg",true,false,false,0);
        assert !MessagePreview.eligible("msg",false,true,false,0);
        assert !MessagePreview.eligible("msg",false,false,true,0);
        for(String category:new String[]{"call","transport","navigation","promo","service","progress"})
            assert !MessagePreview.eligible(category,false,false,false,0);
        assert MessagePreview.fromNotification("a","微信",null,null,0)==null;
        assert MessagePreview.fromNotification("a","微信"," \r\n","\u202e\t ",0)==null;
        MessagePreview m=MessagePreview.fromNotification("a","微信"," 小林 ","你好\n\t   世界\u202e！",1000);
        assert "小林".equals(m.sender)&&"你好 世界！".equals(m.body)&&m.until==5500;
        assert m.same(MessagePreview.fromNotification("a","微信","小林","你好 世界！",2000));
        assert !m.same(MessagePreview.fromNotification("a","微信","小林","下一条",2000));
        assert !m.same(MessagePreview.fromNotification("b","微信","小林","你好 世界！",2000));
        m=MessagePreview.fromNotification("b","短信","短信",null,0);
        assert m.sender.isEmpty()&&"收到新消息".equals(m.body);
        StringBuilder longText=new StringBuilder("好");
        for(int i=0;i<200;i++)longText.append("🙂");
        m=MessagePreview.fromNotification("c","QQ",longText,longText,0);
        assert m.sender.length()==47&&m.body.length()==159;
        assert !Character.isHighSurrogate(m.body.charAt(m.body.length()-1));
        System.out.println("Message preview: allowlist, privacy, age, duplicates, multiline and Unicode passed");
    }
}
