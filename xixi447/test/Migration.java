package io.xixi.go447.local;
import io.xixi.go447.Direct211;
import io.xixi.go447.PairScope;
import java.io.*;
import java.util.*;
import java.security.*;
import java.security.spec.*;
import javax.crypto.spec.SecretKeySpec;
import static io.xixi.go447.local.BowlJson.*;
public class Migration {
    static byte[] dec(String s){return Base64.getDecoder().decode(s);}
    static String enc(byte[] a){return Base64.getEncoder().encodeToString(a);}
    interface Op {void go()throws Exception;}
    static void deny(Op op)throws Exception{try{op.go();throw new AssertionError();}catch(IOException|GeneralSecurityException expected){}}
    static byte[] book()throws Exception{
        MemoryPack p=Check.pack(true);List<Object> rows=new ArrayList<>();
        for(MemoryPack.Entry e:p.entries)rows.add(map("id",e.id,"kind",e.kind,"date",e.date,"text",e.body));
        return bytes(map("v",1,"persona",p.persona,"entries",rows));
    }
    static void wait(java.util.function.BooleanSupplier test)throws Exception{
        long end=System.nanoTime()+12000000000L;
        while(!test.getAsBoolean()){require(System.nanoTime()<end);Thread.sleep(15);}
    }
    public static void main(String[] args)throws Exception{
        BufferedReader reader=new BufferedReader(new InputStreamReader(System.in,"UTF-8"));
        String[] v=reader.readLine().split(" ");
        boolean seed=v[0].equals("seed"),pending=v[1].equals("pending");
        final String room=Check.S=v[2],old=Check.G=v[3],id=v[4];
        byte[] db=dec(v[5]);
        SecretKeySpec key=new SecretKeySpec(dec(v[6]),"AES");
        KeyFactory factory=KeyFactory.getInstance("RSA");
        KeyPair pair=new KeyPair(factory.generatePublic(new X509EncodedKeySpec(dec(v[7]))),factory.generatePrivate(new PKCS8EncodedKeySpec(dec(v[8]))));
        if(seed)Direct211.create(db,room);
        File dir=new File("vault").getAbsoluteFile();
        DailyJournal journal=new DailyJournal(new File("daily").getAbsoluteFile(),key,d->{});
        DailyInbox box=new DailyInbox(journal,PairScope::watermark,PairScope::untilMs,()->true,System::currentTimeMillis,()->System.nanoTime()/1000000);
        MemoryVault vault=new MemoryVault(dir,key,(s,f)->pair,d->{},(s,x)->PairScope.idle(s,x::run),PairScope::date,Check.TEST_PIN);
        box.attachMemory(vault);
        try(Direct211 direct=new Direct211(db)){
            require(room.equals(direct.sid()));
            if(seed){
                byte[] der=box.memoryAction(room,"export",null);
                System.out.println(enc(der)+" "+enc(book()));
                byte[] envelope=dec(reader.readLine());
                byte[] damaged=envelope.clone();damaged[damaged.length-1]^=1;
                deny(()->vault.install(room,damaged));
                byte[] prior=envelope.clone();System.arraycopy(DailyInbox.utf("XXMEM5\r\n"),0,prior,0,8);
                deny(()->vault.install(room,prior));
                deny(()->vault.install(room,Arrays.copyOf(envelope,envelope.length-8)));
                KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);KeyPair other=gen.generateKeyPair();
                deny(()->MemoryPack.open(envelope,other,Check.TEST_PIN));
                deny(()->MemoryPack.open(envelope,pair,MemoryPins.EXPECT));
                deny(()->vault.install(Check.rid(),envelope));
                require(!dir.exists());
                box.memoryAction(room,"install",envelope);
                require(!vault.verify(room).enabled);
                deny(()->vault.install(room,envelope));
                box.memoryAction(room,"on",null);require(vault.verify(room).enabled);
                // Synthetic retired question journal in the new app. No real database migration.
                long end=System.currentTimeMillis()+120000;
                journal.write(room,"grant",map("v",1,"sessionId",room,"grantId",old,"afterSeq",1,"untilMs",end,
                    "tree",ScreenPin.TREE,"target",Target211.CHOICE,"scope",Target211.TEXT,"runtime",DailyInbox.RUNTIME,
                    "plugin",DailyInbox.hash("retired"),"phone",DailyInbox.hash("retired-key"),"revoked",true));
                for(int i=0;i<2;i++){
                    String q=i==0?Check.Q:Check.C,a=i==0?Check.A:"收到纠正。";
                    Check.HOST=Check.rid();Map<String,Object> row=Check.row(2+i*2,q,a);
                    row.putAll(map("v",1,"afterSeq",1,"untilMs",end));
                    String priorId=str(row,"requestId");
                    if(pending&&i==1){
                        row.putAll(map("state","queued","issue","","calls",0,"saves",0,"text","","source","","runtime","",
                            "answerSha16","","finish","","model","","assistantMessageId",""));
                        direct.waiting(priorId,q,old,end);
                    }else direct.legacy(priorId,q,a);
                    journal.write(room,priorId,row);
                }
                System.out.println("SEALED "+direct.identity());return;
            }
            require(vault.verify(room).pack.entries.size()==69&&vault.active(room).enabled);
            require(direct.identity().equals(v[9])||v[0].equals("again"));
            direct.attach(box);
            String q="你以前能生图吗？请按我后来纠正的话说。",answer="隔离文字 "+DailyInbox.hash(q).substring(0,12);
            if(v[0].equals("again")){
                require(direct.size()==7&&direct.answer(id).equals(answer)&&!direct.busy()&&direct.sent()==0);
                direct.tick();require(direct.sent()==0&&!direct.ready());
                box.memoryAction(room,"off",null);require(!vault.verify(room).enabled);
                System.out.println("COLD-LOCAL");return;
            }
            direct.checkPrior(old,pending);
            Account.init(()->new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start());
            Account.login(DailyPair.hex(ScreenProtocol.random(32)),240000);
            KeyPairGenerator g=KeyPairGenerator.getInstance("EC");g.initialize(256);KeyPair phone=g.generateKeyPair();
            long now=System.currentTimeMillis();
            deny(()->box.begin(room,direct.size(),now+90000,phone,MemoryPins.TREE,0,Target211.CHOICE));
            if(pending){
                require(!box.idleForScreen(room)&&Boolean.TRUE.equals(box.status(room).get("priorBlocked")));
                deny(()->box.begin(room,direct.size(),now+90000,phone,ScreenPin.TREE,0,Target211.CHOICE));
                deny(()->box.memoryAction(room,"export",null));deny(()->vault.toggle(room,false));
                require(direct.busy()&&direct.sent()==0);
                System.out.println("BLOCKED");return;
            }
            List<Map<String,Object>> prior=List.of(journal.read(room,direct.prior(2),DailyJournal.NEW),journal.read(room,direct.prior(4),DailyJournal.NEW));
            String context=MemorySearch.render(vault,room,q,List.of(),prior,65536);
            require(context.contains("合成人设")&&context.contains("本人更正")&&!context.contains(Check.A)&&context.contains("以前能生图"));
            direct.review(true);
            if(v[0].equals("optional")){
                String fake=DailyInbox.hash("argon-synthetic-test-only");
                require(!Account.permitted());
                Account.initArgon(()->new ProcessBuilder(args).redirectError(ProcessBuilder.Redirect.INHERIT).start());
                deny(()->box.beginArgon(room,direct.size(),now+90000,phone,Account.current().token,true,true,true));
                Account.clear();
                for(int n=0;n<3;n++){
                    final int i=n;
                    deny(()->box.beginArgon(room,direct.size(),now+90000,phone,fake,i!=0,i!=1,i!=2));
                }
                DailyLink link=box.beginArgon(room,direct.size(),now+90000,phone,fake,true,true,true);
                require(link.argon&&Account.current()==null&&Account.permitted());
                deny(()->new ScreenSession("隔离",()->true,()->System.nanoTime()/1000000,0,true,45000));
                wait(()->Boolean.TRUE.equals(box.status(room).get("enabled")));direct.review(false);
                wait(()->{direct.tick();return direct.ready();});
                direct.ask(id,"合成日常文字",link.grant);
                wait(()->{direct.tick();return !direct.busy();});
                require(direct.sent()==1&&direct.answer(id).startsWith("合成回声 "));
                Map<String,Object> result=box.lookup(room,id);Argon.check(result,true);
                require(Argon.SOURCE.equals(str(result,"source"))&&Argon.MODEL.equals(str(result,"model")));
                box.pause(room);Account.clear();require(!Account.permitted());
                System.out.println("OPTIONAL");return;
            }
            DailyLink link=box.begin(room,direct.size(),now+90000,phone,ScreenPin.TREE,0,Target211.CHOICE);
            require(!link.grant.equals(old));
            wait(()->Boolean.TRUE.equals(box.status(room).get("enabled")));direct.review(false);
            wait(()->{direct.tick();return direct.ready();});
            direct.ask(id,q,link.grant);
            wait(()->{direct.tick();return !direct.busy();});
            direct.completed(id,q,answer,link.grant);require(direct.sent()==1);
            box.pause(room);Account.clear();
            System.out.println("ONCE");
        }
    }
}
