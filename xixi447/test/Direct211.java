package io.xixi.go447;
import java.io.*;
import java.util.*;
import javax.crypto.spec.SecretKeySpec;
import io.xixi.go447.local.DailyInbox;
import static io.xixi.go447.BowlJson.*;
/** Synthetic user events at the authenticated phone port. Real Direct store and drive. */
public final class Direct211 implements AutoCloseable {
    private final DmStore store;
    private DailyDrive drive;
    private int submissions;
    public int sent(){return submissions;}
    public void checkPrior(String grant,boolean pending)throws Exception{
        require(!ready()&&busy()==pending);
        for(int seq:new int[]{2,4}){
            String id=prior(seq),q=str(store.find(id),"text");
            Map<String,Object> op=map("op","ask","clientMessageId",id,"grantId",grant,"text",q);
            require(Boolean.TRUE.equals(drive.receive(op).get("duplicate")));
            op.put("text",q+"改");require("CONFLICT".equals(drive.receive(op).get("error")));
        }
        require("NOT_ARMED".equals(drive.receive(map("op","ask","clientMessageId",UUID.randomUUID().toString(),
            "grantId",grant,"text","新题")).get("error")));
        for(int i=0;i<4;i++)tick();
        require(!ready()&&busy()==pending&&submissions==0);
    }
    public String answer(String id)throws Exception{
        Map<String,Object> row=store.result(id);
        return row==null?"":str(row,"text");
    }
    public String at(int seq)throws Exception{return str(store.page(seq-1,1).get(0),"text");}
    public String identity()throws Exception{
        DmWire.Grant g=store.current();
        require(store.lasting()&&store.opted()&&store.enabled()&&PairScope.watermark(g.id)==size());
        return DailyDrive.sha256(g.id+"|"+g.start+"|"+g.until+"|"+g.route.scope()+"|"+DmWire.b64(DmWire.sha(g.key)));
    }
    public static void create(byte[] key,String sid)throws Exception{
        File dir=new File("pair-only/ph");require(dir.mkdirs());
        DmStore db=new DmStore(dir,new SecretKeySpec(key,"AES"),false,d->{});
        DmWire.Grant grant=new DmWire.Grant(new Route("100.64.0.1","100.64.0.2",""),sid,System.currentTimeMillis(),java.security.SecureRandom.getSeed(32));
        db.bind(grant);db.renew(grant.id);
        db.append(UUID.randomUUID().toString(),"pc","合成交接甲","","manual","manual");
    }
    public Direct211(byte[] key)throws Exception{
        store=new DmStore(new File("pair-only/ph"),new SecretKeySpec(key,"AES"),false,d->{});
        require(store.lasting()&&store.enabled());PairScope.attach(store);
        require("合成交接甲".equals(store.page(0,1).get(0).get("text")));
    }
    public String sid(){return store.current().id;}
    public int size(){return store.size();}
    public String grant()throws Exception{return str(drive.snapshot(),"grantId");}
    public boolean busy(){return !store.turn().isEmpty();}
    public String prior(int seq)throws Exception{return str(store.page(seq-1,1).get(0),"clientMessageId");}
    public void waiting(String id,String q,String grant,long until)throws Exception{
        store.intend(map("id",id,"grantId",grant,"sessionId",sid(),"afterSeq",1,"seq",size()+1,
            "inputHash",DailyDrive.sha256(q),"reply",UUID.randomUUID().toString(),"untilMs",until));
        store.append(id,"pc",q,"","manual","manual");
        require(busy()&&store.result(id)==null);
    }
    public void legacy(String id,String q,String a)throws Exception{
        store.append(id,"pc",q,"","manual","manual");
        store.append(UUID.randomUUID().toString(),"phone",a,id,"final",DailyDrive.SOURCE);
    }
    public void attach(DailyInbox box)throws Exception{
        DailyAdapter real=new DailyAdapter(box);
        drive=new DailyDrive(store,new DailyDrive.Box(){
            public Map<String,Object> status(String s)throws Exception{return real.status(s);}
            public Map<String,Object> receive(String s,long seq,String id,String text)throws Exception{
                submissions++;return real.receive(s,seq,id,text);
            }
            public Map<String,Object> lookup(String s,String id)throws Exception{return real.lookup(s,id);}
            public void stop(String s,boolean r)throws Exception{real.stop(s,r);}
        });
        drive.tick();require(!ready());
    }
    public boolean ready(){return Boolean.TRUE.equals(drive.snapshot().get("ready"));}
    public void review(boolean on){drive.review(on);}
    public void tick(){drive.tick();}
    public void ask(String id,String text,String g)throws Exception{
        Map<String,Object> q=map("op","ask","grantId",g,"clientMessageId",id,"text",text);
        Map<String,Object> first=drive.receive(q);
        require(Boolean.TRUE.equals(first.get("ok"))&&Boolean.FALSE.equals(first.get("duplicate"))&&busy());
        require(Boolean.TRUE.equals(drive.receive(q).get("duplicate")));
        q.put("text",text+"改");require("CONFLICT".equals(drive.receive(q).get("error")));
        q.put("clientMessageId",UUID.randomUUID().toString());require("NOT_ARMED".equals(drive.receive(q).get("error")));
        drive.tick();
    }
    public void completed(String id,String body,String answer,String g)throws Exception{
        require(!busy()&&size()==7);
        Map<String,Object> r=store.result(id);
        require(r!=null&&str(r,"text").equals(answer)&&str(r,"kind").equals("final")&&str(r,"source").equals(DailyDrive.SOURCE));
        require(Boolean.TRUE.equals(drive.receive(map("op","ask","clientMessageId",id,"grantId",g,"text",body)).get("duplicate")));
        drive.tick();require(!busy()&&size()==7);
    }
    public void close(){if(drive!=null)drive.close();}
}
