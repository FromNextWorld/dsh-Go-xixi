package io.xixi.go447.local;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.io.*;
import static io.xixi.go447.local.BowlJson.*;
import static io.xixi.go447.local.ScreenProtocol.clear;

/** Only one anonymous pipe pair and one question per child. No restart after an uncertain send. */
final class PrivatePipe implements AutoCloseable {
    private final Process process;
    private final BufferedInputStream input;
    private final OutputStream output;
    private final Account.Epoch account;
    private final String session,grant;
    private final BooleanSupplier validity;
    private final long until,deadline;
    private final AtomicBoolean closed=new AtomicBoolean();
    private static final ScheduledExecutorService timers=Executors.newSingleThreadScheduledExecutor(r->{
        Thread t=new Thread(r,"expiry447");t.setDaemon(true);return t;
    });
    private final ScheduledFuture<?> reaper;
    PrivatePipe(Account.Epoch epoch,String sid,String gid,long end,BooleanSupplier valid)throws Exception{
        require(epoch!=null&&epoch.live()&&DailyInbox.uuid(sid)&&DailyInbox.uuid(gid)&&!sid.equals(gid)&&valid.getAsBoolean());
        account=epoch;session=sid;grant=gid;validity=valid;
        long now=System.currentTimeMillis();
        until=Math.min(Math.min(end,epoch.until),now+600000);require(until>now);
        deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(until-now);
        synchronized(Account.class){process=Account.start(this,account);}
        input=new BufferedInputStream(process.getInputStream());output=process.getOutputStream();
        reaper=timers.scheduleAtFixedRate(()->{try{if(!live())close();}catch(Throwable denied){close();}},100,100,TimeUnit.MILLISECONDS);
        ScreenGate.async(()->{try(InputStream err=process.getErrorStream()){byte[] b=new byte[1024];while(err.read(b)!=-1)clear(b);}catch(Exception ignored){}});
    }
    boolean live(){return !closed.get()&&account.live()&&System.nanoTime()<deadline&&System.currentTimeMillis()<until&&validity.getAsBoolean();}
    void open(String scope)throws Exception{
        require(!account.argon&&(Target211.TEXT.equals(scope)||Target211.SESSION.equals(scope)));
        ack(send(map("v",1,"op","open","sessionId",session,"grantId",grant,"accountId",account.id,"scope",scope,
            "provider",Target211.PROVIDER,"model",Target211.MODEL,"untilMs",until,"token",account.token)),"opened");
    }
    void openArgon(String alias)throws Exception{
        require(account.argon&&DailyInbox.uuid(alias));
        ack(send(map("v",1,"op","open","sessionId",session,"grantId",grant,"accountId",account.id,
            "scope",Argon.SCOPE,"provider",Argon.PROVIDER,"model",Argon.MODEL,"untilMs",until,
            "apiKey",account.token,"goSessionId",alias,"terms",true,"balanceOff",true)),"opened");
    }
    void arm(String id,String text,String jpeg)throws Exception{
        require(!account.argon||"".equals(jpeg));
        ack(send(map("v",1,"op","arm","sessionId",session,"requestId",id,"grantId",grant,"accountId",account.id,
            "textSha256",DailyInbox.hash(text),"imageSha256",jpeg)),"armed");
    }
    private static void ack(Map<String,Object> m,String state)throws Exception{require(m.size()==2&&num(m,"v")==1&&state.equals(m.get("state")));}
    Map<String,Object> send(Map<String,Object> m)throws Exception{return send(bytes(m));}
    Map<String,Object> send(byte[] raw)throws Exception{
        byte[] buf=new byte[65537];
        ScheduledFuture<?> kill=timers.schedule(this::close,12,TimeUnit.SECONDS);
        try{
            require(raw.length>0&&raw.length<=65536&&live());
            for(byte b:raw)require(b!=10&&b!=13);
            output.write(raw);output.write(10);output.flush();
            int n=0;
            while(true){
                int b=input.read();require(b>=0&&n<=65536&&b!=13);
                if(b==10)break;buf[n++]=(byte)b;
            }
            require(live()&&n>0);
            byte[] reply=Arrays.copyOf(buf,n);
            try{return parse(reply);}finally{clear(reply);}
        }finally{kill.cancel(false);clear(raw);clear(buf);}
    }
    public void close(){
        if(!closed.compareAndSet(false,true))return;
        if(reaper!=null)reaper.cancel(false);
        try{process.destroyForcibly();}finally{Account.release(this);}
        try{output.close();}catch(Exception ignored){}
        try{input.close();}catch(Exception ignored){}
    }
}
