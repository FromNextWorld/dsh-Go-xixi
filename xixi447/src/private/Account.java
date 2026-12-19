package io.xixi.go447.local;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static io.xixi.go447.local.BowlJson.require;

/** A login generation is process-local. Neither the session alias nor the token is an IPC API. */
final class Account {
    interface Launch {Process start() throws Exception;}
    static final class Epoch {
        final String id=UUID.randomUUID().toString();
        final long until,ends;
        final String token;
        final boolean argon;
        Epoch(String t,long duration)throws Exception {this(t,duration,false);}
        private Epoch(String t,long duration,boolean dedicated)throws Exception {
            argon=dedicated;
            require(t!=null&&t.matches("[!-~]{16,4096}")&&duration>0&&duration<=DailyInbox.MAX);
            token=t;until=System.currentTimeMillis()+duration;ends=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(duration);
        }
        boolean live(){return this==(argon?optional:active)&&System.currentTimeMillis()<until&&System.nanoTime()<ends;}
        String pin(){return DailyInbox.hash((argon?RuntimeLock.ARGON:ScreenPin.TREE)+"|"+id);}
    }
    private static volatile Epoch active;
    private static volatile Epoch optional;
    private static Launch launcher,dedicated;
    static synchronized void initArgon(Launch l){if(dedicated==null)dedicated=l;}
    static synchronized Epoch approve(String key,long ms,boolean basis,boolean balanceOff,boolean content)throws Exception{
        require(basis&&balanceOff&&content&&ms<=Argon.MAX&&busy==null&&optional==null&&dedicated!=null);
        require(current()==null||!current().token.equals(key));
        return optional=new Epoch(key,ms,true);
    }
    static synchronized void forget(Epoch e){if(optional==e)optional=null;}
    static boolean permitted(){Epoch a=optional;return a!=null&&a.live();}
    private static PrivatePipe busy;
    static synchronized void init(Launch l){if(launcher==null)launcher=l;}
    static synchronized void login(String token,long duration)throws Exception{
        clear();active=new Epoch(token,duration);
    }
    static Epoch current(){Epoch a=active;return a!=null&&a.live()?a:null;}
    static long limit(){Epoch a=current();return a==null?0:a.until;}
    static synchronized void clear(){
        active=null;optional=null;
        if(busy!=null)busy.close();
    }
    static synchronized Process start(PrivatePipe p,Epoch account)throws Exception{
        require(account!=null&&account.live()&&busy==null);
        Launch target=account.argon?dedicated:launcher;require(target!=null);
        Process child=target.start();busy=p;return child;
    }
    static synchronized void release(PrivatePipe p){if(busy==p)busy=null;}
}
