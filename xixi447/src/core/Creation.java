package io.xixi.go447;

import java.io.*;
import java.security.*;
import java.security.interfaces.*;
import java.security.spec.*;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;

/** Phone authority. No chat listener, Go access, commands, file paths or sockets. Called under Engine. */
final class Creation {
    static final String CAP="create445/v1", HOME=CreateDestination.ID;
    static final String SCOPE="creative-only447/v1";
    static final long REVIEW=90000, SUBMIT=1800000, PICKUP=7L*86400000;
    private final DmStore store;
    private String room="",notice="",reviewId="";
    private long openedAt;
    private Map<String,Object> ledger;
    Creation(DmStore s){store=s;}

    // The private selection UI is the only caller. A future on-phone selector may propose, never authorize.
    interface TurnChoice { Choice choose(String thisTurnOnly) throws Exception; }
    static final TurnChoice LOCAL_RULES=text->{
        DmStore.text(text);require(text.length()<=160);
        String[] names={"生图 ","新表情 ","做视频 ","做游戏 "};
        String[] tools={"image","meme","video","game"};
        for(int i=0;i<tools.length;i++)if(text.startsWith(names[i])){
            String brief=text.substring(names[i].length()).trim();
            require(i!=1||brief.length()<=18);
            return new Choice(tools[i],brief,"generate-once");
        }
        require(text.startsWith("表情 "));
        String phrase=text.substring(3).trim();
        String[] keys={"困|睡觉|晚安","脑子|转不动","抱歉|对不起","服务器|繁忙","饭|饿|吃","打牌|秒我","这个是我","臭鸡蛋","大王","骂我"};
        String[] ids={"10","08","04","09","01","03","02","05","06","07"};
        for(int i=0;i<keys.length;i++)if(java.util.regex.Pattern.compile(keys[i]).matcher(phrase).find())
            return new Choice("meme",ids[i],"reuse");
        throw new IOException("no selection");
    };
    static final class Choice {
        final String tool,brief,permit;
        Choice(String t,String b,String p)throws Exception {
            require(Arrays.asList("image","meme","video","game").contains(t));
            DmStore.text(b);
            require(b.equals(b.trim())&&b.length()<=160&&utf(b).length<=480);
            require(b.matches("[\\u3400-\\u9fffA-Za-z0-9 ，。？！、：‘’“”《》【】（）·…—]+"));
            require(("reuse".equals(p)&&"meme".equals(t)&&b.matches("0[1-9]|10"))
                    ||"generate-once".equals(p));
            require(!"meme".equals(t)||b.length()<=18);
            tool=t;brief=b;permit=p;
        }
    }
    static String hex(byte[] data)throws Exception{
        StringBuilder b=new StringBuilder();
        for(byte v:sha(data))b.append(String.format(Locale.ROOT,"%02x",v&255));
        return b.toString();
    }
    static byte[] random(int n){byte[] b=new byte[n];new SecureRandom().nextBytes(b);return b;}
    static PublicKey pub(String s,String algo)throws Exception{
        PublicKey k=KeyFactory.getInstance(algo).generatePublic(new X509EncodedKeySpec(raw(s)));
        require(b64(k.getEncoded()).equals(s));
        if("RSA".equals(algo))require(((RSAPublicKey)k).getModulus().bitLength()==3072);
        else require(((ECPublicKey)k).getParams().getOrder().bitLength()==256);
        return k;
    }
    private static String[] identity(String home)throws Exception{
        require(home.length()<=1024);
        String[] f=home.split("\\.",-1);
        require(f.length==3&&"XH445".equals(f[0]));
        pub(f[1],"RSA");pub(f[2],"EC");return f;
    }
    private void open()throws Exception{
        require(store.lasting()&&store.enabled());
        String r=store.current().id;
        if(!room.equals(r)||ledger==null){
            endReview();notice="";
            ledger=store.creative("index",null);room=r;
            if(ledger.isEmpty())ledger=map("latest","","home","","phone","","secret","","since",0L,"count",0);
        }
    }
    void clear(){room="";ledger=null;notice="";endReview();}
    void endReview(){reviewId="";openedAt=0;}
    static Choice idea(int hour)throws Exception{
        require(hour>=0&&hour<24);
        return new Choice("meme",hour>=22||hour<6?"10":hour>=14&&hour<18?"08":"01","reuse");
    }
    Map<String,Object> suggest(String expectedRoom,String latest,String pick)throws Exception{
        open();require(room.equals(expectedRoom)&&latest.equals(str(ledger,"latest"))&&!str(ledger,"home").isEmpty());
        Choice c=idea(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY));
        require(c.brief.equals(pick));
        String id=UUID.randomUUID().toString();
        propose(id,c,str(ledger,"home"),true,true);
        return inspect();
    }
    String notice(){return notice;}
    Map<String,Object> fromTurn(String expectedRoom,String thisTurnOnly,TurnChoice choose)throws Exception{
        open();require(room.equals(expectedRoom)&&!str(ledger,"home").isEmpty());
        Choice c=choose.choose(thisTurnOnly);
        propose(UUID.randomUUID().toString(),c,str(ledger,"home"),true);
        return inspect();
    }
    private Map<String,Object> row(String id)throws Exception{
        require(uuid(id));Map<String,Object> r=store.creative(id,null);
        require(id.equals(r.get("id")));return r;
    }
    private void put(Map<String,Object> r)throws Exception{store.creative(str(r,"id"),r);}
    private void flush()throws Exception{store.creative("index",ledger);}
    private boolean pending(Map<String,Object> r,long now)throws Exception{
        long elapsed=System.nanoTime()-openedAt;
        return "review".equals(r.get("state"))&&reviewId.equals(r.get("id"))
            &&now>=num(r,"at")&&now-num(r,"at")<REVIEW&&elapsed>=0&&elapsed<REVIEW*1000000L;
    }
    Map<String,Object> inspect()throws Exception{
        open();String id=str(ledger,"latest");
        if(id.isEmpty())return map();
        Map<String,Object> r=row(id);
        return map("room",room,"id",id,"at",num(r,"at"),"pending",pending(r,System.currentTimeMillis()),
            "state",state(r),"tool",str(r,"tool"),"brief",str(r,"brief"),"permit",str(r,"permit"),
            "home",hex(utf(str(r,"home"))),"phone",phonePrint(),"source",str(r,"source"),"local",r.get("local"),
            "idea",Boolean.TRUE.equals(r.get("idea")));
    }
    private String phonePrint()throws Exception{
        String v=str(ledger,"phone");return v.isEmpty()?"":hex(raw(v));
    }
    private String state(Map<String,Object> r)throws Exception{
        String state=str(r,"state");
        long now=System.currentTimeMillis();
        if("review".equals(state)&&!pending(r,now))return "expired";
        if("sealed".equals(state)&&now>num(r,"until"))return "expired";
        return state;
    }
    private void propose(String id,Choice choice,String home,boolean local)throws Exception{
        propose(id,choice,home,local,false);
    }
    private void propose(String id,Choice choice,String home,boolean local,boolean idea)throws Exception{
        long now=System.currentTimeMillis();
        identity(home);
        require(str(ledger,"home").isEmpty()||home.equals(str(ledger,"home")));
        require(store.creativeVacant(id)&&store.creative(id,null).isEmpty());
        String latest=str(ledger,"latest");
        if(!latest.isEmpty())require(!pending(row(latest),now));
        require(now>=num(ledger,"since"));
        if(now-num(ledger,"since")>=86400000L){ledger.put("since",now);ledger.put("count",0);}
        require(num(ledger,"count")<12);
        Map<String,Object> r=map("id",id,"tool",choice.tool,"brief",choice.brief,"permit",choice.permit,
            "home",home,"at",now,"local",local,"idea",idea,"state","review","source","","stage",0,"receipt","");
        put(r);ledger.put("latest",id);ledger.put("count",num(ledger,"count")+1);flush();
        reviewId=id;openedAt=System.nanoTime();
    }
    // The only grant constructor is local to the phone. A stale dialog cannot approve another request.
    Map<String,Object> decide(Map<String,Object> preview,boolean allow)throws Exception{
        require(!preview.isEmpty()&&preview.equals(inspect())&&Boolean.TRUE.equals(preview.get("pending")));
        Map<String,Object> r=row(str(preview,"id"));
        if(!allow){r.put("state","denied");put(r);endReview();return inspect();}
        String home=str(r,"home");
        String[] f=identity(home);
        if(str(ledger,"phone").isEmpty()){
            KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));
            KeyPair pair=gen.generateKeyPair();
            ledger.put("phone",b64(pair.getPublic().getEncoded()));
            ledger.put("secret",b64(pair.getPrivate().getEncoded()));
            ledger.put("home",home);flush();
        }
        require(home.equals(str(ledger,"home")));
        long at=System.currentTimeMillis();require(pending(r,at));
        byte[] key=random(32),iv=random(12),reply=random(32);
        try{
            Map<String,Object> payload=map("version",CAP,"target",HOME,"id",str(r,"id"),
                "tool",str(r,"tool"),"brief",str(r,"brief"),"permit",str(r,"permit"),
                "issuer","phone-manual","issued",at,"expires",at+SUBMIT,
                "home",hex(utf(home)),"reply",b64(reply));
            Cipher wrap=Cipher.getInstance("RSA/ECB/OAEPPadding");
            wrap.init(Cipher.ENCRYPT_MODE,pub(f[1],"RSA"),
                new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT));
            String base="XJ445."+str(ledger,"phone")+"."+b64(wrap.doFinal(key))+"."+b64(iv);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));
            c.updateAAD(utf(base));
            String signed=base+"."+b64(c.doFinal(bytes(payload)));
            Signature sig=Signature.getInstance("SHA256withECDSA");
            sig.initSign(KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(raw(str(ledger,"secret")))));
            sig.update(utf(signed));
            String task=signed+"."+b64(sig.sign());
            r.put("task",task);r.put("request",hex(utf(signed)));r.put("reply",b64(reply));
            require(pending(r,System.currentTimeMillis())&&store.creativeVacant(str(r,"id")));
            r.put("state","sealed");r.put("until",at+SUBMIT);put(r);endReview();
            if(Boolean.TRUE.equals(r.get("local")))notice=str(r,"id");
        }finally{Arrays.fill(key,(byte)0);Arrays.fill(reply,(byte)0);}
        return inspect();
    }
    private Map<String,Object> status(Map<String,Object> r)throws Exception{
        return map("ok",true,"id",str(r,"id"),"state",state(r),"tool",str(r,"tool"),"source",str(r,"source"),
            "permit",str(r,"permit"),"phone",phonePrint(),"until",r.containsKey("until")?num(r,"until"):0L,
            "home",hex(utf(str(r,"home"))),"request",r.containsKey("request")?str(r,"request"):"");
    }
    private Map<String,Object> receipt(Map<String,Object> r,String head)throws Exception{
        require(head.length()<4096&&r.containsKey("request")&&System.currentTimeMillis()<=num(r,"until")+PICKUP);
        String[] p=head.split("\\.",-1);require(p.length==3&&p[0].equals("XR445"));
        Signature sig=Signature.getInstance("SHA256withECDSA");
        sig.initVerify(pub(identity(str(r,"home"))[2],"EC"));sig.update(utf("XR445."+p[1]));
        require(sig.verify(raw(p[2])));
        Map<String,Object> m=parse(raw(p[1]));
        require(m.size()==13&&CAP.equals(str(m,"version"))&&HOME.equals(str(m,"target")));
        for(String k:new String[]{"id","request","tool"})require(str(r,k).equals(str(m,k)));
        String st=str(m,"state"),origin=str(m,"source"),type=str(m,"mime");
        boolean reuse="reuse".equals(r.get("permit")),picture=Arrays.asList("image","meme").contains(r.get("tool"));
        long n=num(m,"size"),stage=num(m,"stage");
        require(("queued".equals(st)&&stage==1||("taken".equals(st)||"uncertain".equals(st))&&!reuse&&stage==2
              ||("declined".equals(st)||"ready".equals(st))&&stage==3));
        require(stage>num(r,"stage")||stage==num(r,"stage")&&hex(utf(head)).equals(r.get("receipt")));
        if("ready".equals(st)){
            require((reuse?"asset":"operator").equals(origin)&&n>0);
            require(picture?(type.equals("image/jpeg")||type.equals("image/png"))&&n<=4194304:
                "video".equals(r.get("tool"))?type.equals("video/mp4")&&n<=16777216:type.equals("text/html")&&n<=1048576);
            require(str(m,"sha").matches("[0-9a-f]{64}")&&str(m,"blob").matches("[0-9a-f]{64}"));
            require(picture?str(m,"thumbnail").matches("[0-9a-f]{64}"):str(m,"thumbnail").isEmpty());
        }else{
            require(origin.isEmpty()&&n==0&&type.isEmpty()&&str(m,"sha").isEmpty()&&str(m,"blob").isEmpty()&&str(m,"thumbnail").isEmpty());
        }
        return m;
    }
    Map<String,Object> receive(Map<String,Object> q)throws Exception{
        open();require(CAP.equals(str(q,"op")));String op=str(q,"action"),id=str(q,"id");
        if(op.equals("latest")){require(q.size()==3&&id.isEmpty());id=str(ledger,"latest");}
        require(uuid(id));
        if(op.equals("propose")){
            require(q.size()==8&&"manual".equals(str(q,"origin")));
            propose(id,new Choice(str(q,"tool"),str(q,"brief"),str(q,"permit")),str(q,"home"),false);
        }else if(op.equals("lookup")||op.equals("latest"))require(q.size()==3);
        else if(op.equals("export")){
            require(q.size()==3);Map<String,Object> r=row(id);
            require("sealed".equals(state(r)));
            Map<String,Object> result=status(r);result.put("task",str(r,"task"));
            if(id.equals(notice))notice="";
            return result;
        }else if(op.equals("check")||op.equals("collect")){
            boolean check=op.equals("check");require(q.size()==(check?4:5));
            Map<String,Object> r=row(id);String head=str(q,"header");
            Map<String,Object> m=receipt(r,head);
            boolean done="ready".equals(m.get("state"));
            if(check){
                Map<String,Object> res=status(r);res.put("manifest",m);
                if(done)res.put("key",str(r,"reply"));return res;
            }
            String data=str(q,"preview");
            if(!str(m,"thumbnail").isEmpty()){
                require(hex(Picture.decode(data)).equals(m.get("thumbnail")));
                store.creativeAppend(id,data);
            }else require(data.isEmpty());
            if(num(r,"stage")<num(m,"stage")){
                r.put("state",str(m,"state"));r.put("receipt",hex(utf(head)));
                r.put("stage",num(m,"stage"));r.put("source",str(m,"source"));put(r);
            }
        }else require(false);
        return status(row(id));
    }
}
