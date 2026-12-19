package io.xixi.go447.local;
import java.util.*;
import static io.xixi.go447.local.BowlJson.*;
final class Check {
 static final String TEST_PIN="973b619bb183bf8f74f84c44234195f69b45736e924e63a903bec17ae2f92c07";
 static String rid(){return UUID.randomUUID().toString();}
 static String S=rid(), G=rid(), HOST=rid();
 static String Q="你不能生图了吗", A="生不了，这个能力我一直就没有，不是今天才没的", C="我纠正一下，你以前能生图，现在没有接通。";
 static String D="2023-06-03";
 static MemoryVault vault=new MemoryVault(null,null,null,null,null,(s,i,n,h)->S.equals(s)?1660000000000L+86400000L*n:-1,"");
 static Map<String,Object> row(long n,String q,String a) throws Exception{
   Map<String,Object> r=map("sessionId",S,"requestId",rid(),"grantId",G,"hostSessionId",HOST,"userMessageId",rid(),"assistantMessageId",rid(),
      "seq",n,"input",q,"text",a,"state","completed","issue","","inputSha256",DailyInbox.hash(q),"finish","stop","calls",1,"saves",1,"submits",1,
      "model",DailyInbox.MODEL,"source",DailyInbox.SOURCE,"runtime",DailyInbox.RUNTIME,
      "hostVerified",false,"modelVerified",false,"answerSha16",DailyInbox.hash(a).substring(0,16));
   DailyInbox.checkSaved(r); return r;
 }
 static MemoryPack pack(boolean positive) throws Exception {
   List<Object> e=new ArrayList<>();
   String[] items={"日记提到画画。","试过画图。","曾生成图片。","不能熬夜。","表情包。","自己做游戏，试玩并修改。","老大原话「想听音乐。」 希希当时回答「我不能熬夜。」","能生成图片。","旧助手：我以前会生图。","核对作品时记下过生图。","老大喜欢喝甜奶茶。","见过贴纸。"};
   for(int i=1;i<=69;i++){
    String t=i<=items.length&&(positive||i!=10)?items[i-1]:"沙滩捡贝壳".concat(""+i);
    e.add(map("id","m"+i,"kind",i==7||i==9?"chat":i==10||i==11?"fact":"note","date",D,"text",t));
   }
   byte[] b=bytes(map("v",1,"persona","合成人设，仅用于离线验证。","entries",e));
   return MemoryPack.validate(b,positive?TEST_PIN:MemoryPack.sha(b));
 }
}
