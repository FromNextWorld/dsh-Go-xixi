package io.xixi.go447.local;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import static io.xixi.go447.local.BowlJson.*;

/** A local approval admits new events only. Every question spends its marker before opening the private host. */
final class DailyLink implements Runnable {
    final String session,grant,fingerprint,pin;
    final long mark,until;
    private final long end;
    private final DailyInbox box;
    private final Account.Epoch account;
    final boolean argon;
    private final String goSessionId;
    private volatile boolean stopped;
    private volatile PrivatePipe child;
    DailyLink(DailyInbox owner,KeyPair kp,String sid,String gid,long seq,long expiry,String peer,int port,Account.Epoch selected)throws Exception{
        box=owner;session=sid;grant=gid;mark=seq;until=expiry;account=selected;
        require(port==0&&account!=null&&until<=account.until);
        argon=account.argon;goSessionId=argon?UUID.randomUUID().toString():"";
        pin=account.pin();require(peer.isEmpty()||peer.equals(pin));
        end=box.elapsed.getAsLong()+until-box.wall.getAsLong();
        fingerprint=MemoryPack.sha(kp.getPublic().getEncoded());
    }
    void start(){ScreenGate.async(this);}
    boolean expired(){return box.wall.getAsLong()>=until||box.elapsed.getAsLong()>=end;}
    boolean allowed(){
        try{return !stopped&&account.live()&&!expired()&&box.pairedUntil.applyAsLong(session)>=until&&box.installed.getAsBoolean();}
        catch(Exception e){return false;}
    }
    boolean live(){return allowed();}
    void stop(boolean remove){stopped=true;if(argon)Account.forget(account);PrivatePipe p=child;if(p!=null)p.close();}
    private void submit(Map<String,Object> request)throws Exception{
        String id=str(request,"requestId");
        require("submit".equals(str(request,"op"))&&box.admissible(this,id));
        long cutoff=Math.min(until,box.wall.getAsLong()+72000);
        try(PrivatePipe p=new PrivatePipe(account,session,grant,cutoff,()->allowed()&&box.admissible(this,id))){
            child=p;
            if(argon)p.openArgon(goSessionId);else p.open(Target211.TEXT);
            p.arm(id,str(request,"text"),"");
            Map<String,Object> receipt=p.send(request);
            require("queued".equals(receipt.get("state"))&&num(receipt,"calls")==0);
            while(allowed()&&box.admissible(this,id)){
                box.response(this,id,receipt);
                if(!"queued".equals(receipt.get("state")))return;
                Thread.sleep(200);
                receipt=p.send(map("v",1,"op","lookup","sessionId",session,"requestId",id));
            }
        }finally{child=null;}
    }
    public void run(){
        try{
            require(allowed());box.bound(this,false);
            while(allowed()){
                Map<String,Object> request=box.take(this);
                if(request==null){Thread.sleep(100);continue;}
                submit(request);
            }
        }catch(Exception failure){/* outcome unknown. The spent marker forbids replay even after restart. */}
        finally{box.lost(this,expired()?"expired":"disconnected",false,allowed());}
    }
}
