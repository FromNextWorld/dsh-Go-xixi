package io.xixi.go447.local;

import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import static io.xixi.go447.local.BowlJson.*;

/** Transport has no dependencies on the conversation, send queue or attachment store. */
final class ScreenProtocol {
    static final String AAD="xixi-screen/1|POST|/v1/screen|4148240";
    static final String SCOPE="screen:session";
    static final int BODY=98304, TEXT=4096;
    private static final SecureRandom RNG=new SecureRandom();
    static final class Fault extends IOException {
        final int status;final String code;
        Fault(int http,String label){super(label);status=http;code=label;}
    }
    static byte[] random(int length){byte[] b=new byte[length];RNG.nextBytes(b);return b;}
    static void clear(byte[] b){if(b!=null)Arrays.fill(b,(byte)0);}
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static String enc(byte[] b){return Base64.getEncoder().encodeToString(b);}
    static byte[] dec(String s)throws Exception{
        byte[] b=Base64.getDecoder().decode(s);
        if(enc(b).equals(s))return b;
        clear(b);throw new IOException("base64");
    }
    private static byte[] crypt(int op,byte[] key,byte[] iv,String aad,byte[] data)throws Exception{
        require(iv.length==12&&key.length==16);
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(op,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));
        c.updateAAD(utf(aad));return c.doFinal(data);
    }
    static final class Opened {
        final String nonce;final byte[] bytes;
        Opened(String n,byte[] b){nonce=n;bytes=b;}
    }
    static Opened open(byte[] key,byte[] raw)throws Fault{
        byte[] iv=null,cipher=null;
        try{
            Map<String,Object> q=parse(raw);require(q.size()==3&&num(q,"v")==1);
            String nonce=str(q,"nonce");require(nonce.length()==16);
            iv=dec(nonce);cipher=dec(str(q,"body"));
            return new Opened(nonce,crypt(Cipher.DECRYPT_MODE,key,iv,AAD,cipher));
        }catch(Exception bad){throw new Fault(401,"UNAUTHORIZED");}
        finally{clear(iv);clear(cipher);clear(raw);}
    }
    static byte[] seal(byte[] key,String requestNonce,int status,byte[] b)throws Exception{
        byte[] iv=random(12),cipher=null;
        try{
            String nonce=enc(iv);require(!nonce.equals(requestNonce));
            cipher=crypt(Cipher.ENCRYPT_MODE,key,iv,"xixi-screen/1|reply|"+requestNonce+"|"+status,b);
            return bytes(map("v",1,"nonce",nonce,"body",enc(cipher)));
        }finally{clear(iv);clear(cipher);clear(b);}
    }
    static void textLimit(String s)throws Fault {
        if(utf(s).length>TEXT||bytes(s).length>TEXT+2)throw new Fault(413,"TEXT_TOO_LARGE");
        if(!DailyInbox.text(s,TEXT)||s.matches("[\\s\\p{Z}\\p{Cf}\\u0085\\uFEFF]*")||
            java.util.regex.Pattern.compile("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f]").matcher(s).find())
            throw new Fault(400,"BAD_REQUEST");
    }
    static final class Frame {
        final String id,text,shortHash,sha256;
        private final Map<String,Object> image;
        private Frame(String i,String t,String h,Map<String,Object> img){id=i;text=t;sha256=h;shortHash=h.substring(0,12);image=img;}
        synchronized byte[] submit(String session,String memory)throws Exception{
            require(image.size()==4&&DailyInbox.uuid(session));
            textLimit(memory);
            byte[] body=bytes(map("v",1,"op","submit","sessionId",session,"requestId",id,"kind","screen",
                "text",text,"history",Collections.emptyList(),"memory",memory,"image",image));
            if(body.length>63052){clear(body);throw new Fault(413,"FRAME_TOO_LARGE");}
            return body;
        }
        synchronized void release(){image.clear();}
    }
    static Frame parseQuestion(byte[] input,long now)throws Fault{
        byte[] jpeg=null;
        try{
            Map<String,Object> q=parse(input);
            require(q.size()==6&&num(q,"v")==1&&"screen".equals(str(q,"kind")));
            String id=str(q,"requestId"),text=str(q,"text");require(DailyInbox.uuid(id));
            long time=num(q,"issuedAt");
            if(time<now-30000||time>now+30000)throw new Fault(408,"STALE");
            textLimit(text);
            try{
                Map<String,Object> img=obj(q.get("image"));
                require(img.size()==4&&"image/jpeg".equals(str(img,"mediaType"))
                    &&num(img,"width")==512&&num(img,"height")==288);
                String data=str(img,"data");
                if(data.length()>54616)throw new Fault(413,"IMAGE_TOO_LARGE");
                jpeg=dec(data);
                if(jpeg.length>ScreenJpeg.MAX)throw new Fault(413,"IMAGE_TOO_LARGE");
                ScreenJpeg.verify(jpeg);
                return new Frame(id,text,MemoryPack.sha(jpeg),img);
            }catch(Fault f){throw f;}catch(Exception invalid){throw new Fault(422,"INVALID_IMAGE");}
        }catch(Fault f){throw f;}catch(Exception malformed){throw new Fault(400,"BAD_REQUEST");}
        finally{clear(input);clear(jpeg);}
    }
    static byte[] success(Frame f,String answer,boolean simulated)throws Exception{
        require(DailyInbox.text(answer,4096)&&answer.length()<=2000);
        if(simulated)require(("隔离图样 "+f.shortHash).equals(answer));
        else require(BrainReply.valid(answer));
        return bytes(map("v",1,"requestId",f.id,"ok",true,"source",simulated?"screen:fixture":SCOPE,"simulated",simulated,"calls",1,"finish","stop","text",answer));
    }
    static byte[] error(Fault f){return bytes(map("v",1,"ok",false,"error",f.code));}
}
