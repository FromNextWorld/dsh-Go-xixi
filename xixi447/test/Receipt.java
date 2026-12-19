package io.xixi.go447.local;
import java.io.*;
import java.util.*;
import static io.xixi.go447.local.BowlJson.*;
/** No executor. This checks the phone parser and a synthetic receiver with trusted scene metadata. */
public class Receipt {
    static long n(Map<String,Object> c,String k,long d)throws Exception{return c.containsKey(k)?num(c,k):d;}
    static boolean b(Map<String,Object> c,String k,boolean d)throws Exception{
        if(!c.containsKey(k))return d;require(c.get(k) instanceof Boolean);return Boolean.TRUE.equals(c.get(k));
    }
    static String classify(Map<String,Object> v)throws Exception{
        Map<String,Object> c=obj(v.get("context"));
        long delta=n(c,"issuedAtDeltaMs",0),age=n(c,"ageMs",0),permit=n(c,"remainingAtAcceptMs",600000),count=n(c,"options",2);
        require(-30000<=delta&&delta<=30000&&age>=0&&age<45000&&age<permit&&age<600000);
        require(b(c,"current",true)&&!b(c,"used",false)&&!b(c,"revoked",false)&&b(c,"sameFrame",true)&&b(c,"authorized",true));
        byte[] bytes=Base64.getDecoder().decode(str(v,"raw"));
        require(bytes.length<=8192);
        Map<String,Object> r=parse(bytes);
        require(r.size()==8&&num(r,"v")==1&&num(r,"calls")==1&&Boolean.TRUE.equals(r.get("ok"))&&"stop".equals(str(r,"finish")));
        require(str(v,"requestId").equals(str(r,"requestId"))&&DailyInbox.uuid(str(v,"requestId")));
        String text=str(r,"text");
        if("screen:fixture".equals(str(r,"source"))){
            require(Boolean.TRUE.equals(r.get("simulated"))&&("隔离图样 "+str(v,"imageHashPrefix")).equals(text));
            return "fixture-only";
        }
        require("screen:session".equals(str(r,"source"))&&Boolean.FALSE.equals(r.get("simulated")));
        int answer=BrainReply.choice(text);require(answer>=0&&answer<=count);
        return "valid-structure-only";
    }
    public static void main(String[] args)throws Exception{
        BufferedReader in=new BufferedReader(new InputStreamReader(System.in,"UTF-8"));
        for(String s;(s=in.readLine())!=null;){
            try{System.out.println(classify(parse(s.getBytes("UTF-8"))));}
            catch(Exception fail){System.out.println("reject");}
        }
    }
}
