package local.roaddeck;

/** One short-lived dashboard message. Does not retain Android notifications or spans. */
final class MessagePreview {
    static final int DURATION=4500;
    final String key,app,sender,body;
    final long until;
    static MessagePreview fromNotification(String key,String app,CharSequence from,CharSequence text,long now){
        String name=line(from,48),content=line(text,160);
        if(name.isEmpty()&&content.isEmpty())return null;
        return new MessagePreview(key,app,name,content,now);
    }
    private MessagePreview(String key,String app,String name,String content,long now){
        this.key=key;this.app=app;
        sender=name.equals(app)?"":name;
        body=content.isEmpty()?"收到新消息":content;
        until=now+DURATION;
    }
    static String source(String pkg,String sms){
        if(pkg==null||pkg.isEmpty())return null;
        if(pkg.equals(sms))return "短信";
        switch(pkg){
            case "com.tencent.mm":return "微信";
            case "com.tencent.mobileqq":return "QQ";
            case "com.tencent.tim":return "TIM";
            case "com.tencent.wework":return "企业微信";
            default:return null;
        }
    }
    static boolean eligible(String category,boolean ongoing,boolean summary,boolean secret,long age){
        return !ongoing&&!summary&&!secret&&age>=0&&age<10000
            &&(category==null||category.isEmpty()||"msg".equals(category));
    }
    boolean same(MessagePreview other){
        return other!=null&&key.equals(other.key)&&app.equals(other.app)&&sender.equals(other.sender)&&body.equals(other.body);
    }
    private static String line(CharSequence text,int max){
        if(text==null)return "";
        StringBuilder out=new StringBuilder();
        boolean space=false;
        for(int i=0;i<Math.min(text.length(),512)&&out.length()<max;){
            int cp=Character.codePointAt(text,i);
            i+=Character.charCount(cp);
            if(Character.isWhitespace(cp)||Character.isSpaceChar(cp)){space=out.length()>0;continue;}
            if(Character.isISOControl(cp)||Character.getType(cp)==Character.SURROGATE||
                Character.getType(cp)==Character.FORMAT&&cp!=0x200d)continue;
            if(out.length()+(space?1:0)+Character.charCount(cp)>max)break;
            if(space)out.append(' ');
            out.appendCodePoint(cp);space=false;
        }
        return out.toString();
    }
}
