package io.xixi.go447;
import java.util.*;
import java.util.concurrent.*;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;

/** Phone only. A new authenticated "ask" event can create one transient right to call receive().
 * The durable marker permits lookup only. Reading history, booting, or reconnecting never mints rights. */
final class DailyDrive implements PhonePort,AutoCloseable {
    interface Box {
        Map<String,Object> status(String room)throws Exception;
        Map<String,Object> receive(String room,long seq,String id,String body)throws Exception;
        Map<String,Object> lookup(String room,String id)throws Exception;
        void stop(String room,boolean revoke)throws Exception;
    }
    static final String SOURCE="go-daily/deepseek-account/deepseek-flash";
    static final String ARGON="go-daily/opencode-go/gemini-4-argon/low";
    private String expectedSource=SOURCE;
    private final DmStore store;
    // Admission and cancellation are ordered without holding the store across a provider call.
    private final Object dispatch=new Object();
    private final Box box;
    private final ScheduledExecutorService io=Executors.newSingleThreadScheduledExecutor(r->{
        Thread t=new Thread(r,"direct-local-inbox");t.setDaemon(true);return t;});
    private final ExecutorService stop=Executors.newSingleThreadExecutor(r->{
        Thread t=new Thread(r,"direct-cut");t.setDaemon(true);return t;});
    private String first="",phase="manual",grant="",room="",failure="";
    private long until,after,serial;
    private String reviewSession="",reviewGrant="",recovered="";
    private long mark=-1,reviewUntil;
    private boolean inert,stalled;
    private boolean enabled,closed,review;
    private int stopping;
    DailyDrive(DmStore s,Box b){store=s;box=b;PairScope.attach(s);}
    void start(){io.scheduleWithFixedDelay(this::tick,0,430,TimeUnit.MILLISECONDS);}
    static String sha256(String text)throws Exception{
        byte[] hash=sha(utf(text));StringBuilder b=new StringBuilder(64);
        for(byte v:hash)b.append("0123456789abcdef".charAt((v>>>4)&15)).append("0123456789abcdef".charAt(v&15));
        return b.toString();
    }
    private boolean live(){
        return !closed&&!review&&stopping==0&&store.enabled()&&store.lasting()&&store.current().id.equals(room)
            &&enabled&&uuid(grant)&&!grant.equals(store.disabled())&&System.currentTimeMillis()<until;
    }
    public Map<String,Object> snapshot(){
        synchronized(store){
            boolean busy=!store.turn().isEmpty();
            boolean ok=live()&&!busy&&!stalled;
            return Collections.unmodifiableMap(map("enabled",live(),"ready",ok,"waiting",busy,"phase",failure.isEmpty()?phase:failure,
                "grantId",ok?grant:"","untilMs",live()?until:0));
        }
    }
    // Must be called just before opening the local, unexported approval screen.
    void review(boolean visible){
        synchronized(store){
            if(visible){
                if(stopping!=0||!store.enabled()||!store.lasting())throw new IllegalStateException();
                mark=store.size();reviewSession=store.current().id;
                reviewGrant=inert&&reviewSession.equals(room)?grant:"";reviewUntil=until;
                phase="checking";
            }
            review=visible;enabled=false;
        }
    }
    public Map<String,Object> receive(Map<String,Object> q)throws Exception{
        require(q.size()==4&&"ask".equals(str(q,"op")));
        String id=str(q,"clientMessageId"),body=str(q,"text"),g=str(q,"grantId");
        require(uuid(id)&&uuid(g));DmStore.text(body);
        synchronized(store){
            Map<String,Object> old=store.find(id);
            if(old!=null){
                if(!body.equals(old.get("text"))||!"pc".equals(old.get("from")))return map("ok",false,"error","CONFLICT");
                return map("ok",true,"duplicate",true,"message",old);
            }
            if(!live()||stalled||!store.turn().isEmpty()||!grant.equals(g)||utf(body).length>4096||store.size()<after)
                return map("ok",false,"error","NOT_ARMED");
            int seq=store.size()+1;
            store.intend(map("expectedSource",expectedSource,"id",id,"grantId",grant,"sessionId",room,"afterSeq",after,"seq",seq,
                "inputHash",sha256(body),"reply",UUID.randomUUID().toString(),"untilMs",until));
            Map<String,Object> row=store.append(id,"pc",body,"","manual","manual");
            first=id;failure="";
            return map("ok",true,"message",row,"duplicate",false);
        }
    }
    public void cancel(boolean revoke)throws Exception{
        synchronized(dispatch){cut(revoke);}
    }
    private void cut(boolean revoke)throws Exception{
        final String local;
        synchronized(store){
            if(store.current()==null)return;
            local=store.current().id;++serial;enabled=false;failure="";first="";phase="stopped";review=false;
            String id=grant;Map<String,Object> turn=store.turn();
            if(!turn.isEmpty())id=str(turn,"grantId");
            store.block(id,revoke);stopping++;inert=false;reviewGrant=recovered="";mark=-1;
        }
        stop.execute(()->{
            try{box.stop(local,revoke);}
            catch(Exception err){synchronized(store){failure="failed";}}
            finally{synchronized(store){stopping--;}}
        });
    }
    private static boolean same(Map<String,Object> task,Map<String,Object> s)throws Exception{
        return (Boolean.TRUE.equals(s.get("argon"))?ARGON:SOURCE).equals(task.getOrDefault("expectedSource",SOURCE))
            &&str(task,"sessionId").equals(str(s,"sessionId"))&&str(task,"grantId").equals(str(s,"grantId"))
            &&num(task,"untilMs")==num(s,"untilMs")&&System.currentTimeMillis()<num(task,"untilMs")
            &&Boolean.FALSE.equals(s.get("revoked"));
    }
    private boolean match(Map<String,Object> task,Map<String,Object> s)throws Exception{
        return Boolean.TRUE.equals(s.get("enabled"))&&same(task,s)
            &&(num(task,"afterSeq")==num(s,"afterSeq")||
               str(task,"id").equals(recovered)&&num(s,"afterSeq")>=num(task,"seq"));
    }
    static void verify(Map<String,Object> task,Map<String,Object> proof)throws Exception{
        require(num(proof,"v")==1&&num(proof,"untilMs")==num(task,"untilMs")&&"completed".equals(str(proof,"state"))&&"stop".equals(str(proof,"finish")));
        require(str(task,"id").equals(str(proof,"requestId"))&&str(task,"sessionId").equals(str(proof,"sessionId"))
            &&str(task,"grantId").equals(str(proof,"grantId"))&&num(task,"seq")==num(proof,"seq")
            &&num(task,"afterSeq")==num(proof,"afterSeq")&&num(task,"seq")>num(task,"afterSeq")
            &&str(task,"inputHash").equals(str(proof,"inputSha256")));
        require(num(proof,"submits")==1&&num(proof,"calls")==1&&num(proof,"saves")==1&&"".equals(str(proof,"issue")));
        Object via=task.getOrDefault("expectedSource",SOURCE);
        if(ARGON.equals(via)){
            require(ARGON.equals(str(proof,"source"))&&"gemini-4-argon".equals(str(proof,"model"))
                &&"gemini-4-argon".equals(str(proof,"declared"))&&"LOW".equals(str(proof,"level")));
        }else require(SOURCE.equals(via)&&SOURCE.equals(str(proof,"source"))&&"deepseek-flash".equals(str(proof,"model"))
            &&!proof.containsKey("declared")&&!proof.containsKey("level"));
        require("0.3.0-rc.2".equals(str(proof,"runtime"))&&Boolean.FALSE.equals(proof.get("hostVerified"))
            &&Boolean.FALSE.equals(proof.get("modelVerified")));
        String body=str(proof,"text");
        require(!body.trim().isEmpty()&&body.length()<=2000&&utf(body).length<=8000&&body.indexOf('\0')<0
            &&sha256(body).substring(0,16).equals(str(proof,"answerSha16")));
    }
    private boolean current(long epoch,String session){
        return !closed&&epoch==serial&&store.enabled()&&store.lasting()&&store.current().id.equals(session);
    }
    private void reject(long epoch,String id,String why)throws Exception{
        synchronized(store){
            if(serial!=epoch||!id.equals(store.turn().get("id")))return;
            first="";failure=why;store.finishTurn(id);
        }
    }
    private void scan()throws Exception{
        final long epoch;
        final String local;
        synchronized(store){
            if(closed||!store.enabled()||!store.lasting()||stopping>0)return;
            epoch=serial;local=store.current().id;
        }
        Map<String,Object> state=box.status(local);
        Map<String,Object> task;String id,body;boolean submit;
        synchronized(store){
            if(!current(epoch,local))return;
            require(local.equals(str(state,"sessionId")));
            if(!room.equals(local)){failure="";first="";room=local;recovered="";}
            String key=str(state,"grantId");
            if(!grant.equals(key))failure="";
            expectedSource=Boolean.TRUE.equals(state.get("argon"))?ARGON:SOURCE;
            grant=key;after=num(state,"afterSeq");until=num(state,"untilMs");
            String stage=str(state,"phase");
            enabled=Boolean.TRUE.equals(state.get("enabled"))&&"READY".equals(stage)&&uuid(grant)&&after>=0&&after<=store.size()
                &&Boolean.FALSE.equals(state.get("revoked"))&&Boolean.FALSE.equals(state.get("resumeOnRestart"))
                &&until>System.currentTimeMillis()&&until<=System.currentTimeMillis()+TERM+300000;
            inert=!enabled&&"PAUSED".equals(stage);
            stalled=!str(state,"pendingId").isEmpty();
            phase=Boolean.TRUE.equals(state.get("interrupted"))?"interrupted":
                enabled?"ready":"ROTATING".equals(stage)||"CONNECT".equals(stage)?"checking":
                inert||"REVOKED".equals(stage)||"EXPIRED".equals(stage)?"stopped":"manual";
            task=store.turn();
            if(Boolean.TRUE.equals(state.get("priorBlocked"))||(!task.isEmpty()&&
                ("storage".equals(state.get("issue"))||!grant.equals(str(task,"grantId"))))){
                enabled=false;phase="interrupted";return;
            }
            // A paused grant can be reused only after a local review, a verified fresh link
            // and an unchanged expiry. A revocation can never be undone for the same grant.
            if(enabled&&room.equals(reviewSession)&&grant.equals(reviewGrant)&&until==reviewUntil&&after==mark){
                if(grant.equals(store.disabled()))store.resumeGrant(grant,mark);
                if(!task.isEmpty()&&same(task,state)&&after>=num(task,"seq"))recovered=str(task,"id");
                reviewGrant="";failure="";
            }
            if(task.isEmpty())return;
            id=str(task,"id");Map<String,Object> input=store.find(id);
            if(store.result(id)!=null){store.finishTurn(id);first="";return;}
            if(input==null||!"pc".equals(input.get("from"))||num(input,"seq")!=num(task,"seq")
                ||!sha256(str(input,"text")).equals(str(task,"inputHash"))){reject(epoch,id,"interrupted");return;}
            body=str(input,"text");submit=first.equals(id);first="";
            if(!submit&&same(task,state)){
                if(review||"ROTATING".equals(stage)||"CONNECT".equals(stage))return;
                if(inert&&("restart".equals(state.get("issue"))||Boolean.TRUE.equals(state.get("interrupted")))){
                    phase="recover";return;
                }
            }
            if(!live()||!match(task,state)){reject(epoch,id,"interrupted");return;}
        }
        // Call 363 without the journal monitor: Android approval may itself query PairScope.
        if(submit){
            synchronized(dispatch){
                synchronized(store){
                    if(!current(epoch,local)||!live()||!id.equals(store.turn().get("id")))return;
                }
                box.receive(local,num(task,"seq"),id,body);
            }
        }
        Map<String,Object> r=box.lookup(local,id);
        String st=str(r,"state");
        if("pending".equals(st)||"queued".equals(st)||"running".equals(st))return;
        // A resumed original number remains interrupted until an authenticated lookup settles it.
        // Do not discard the durable Direct marker during the first tick of the resumed link.
        if(!submit&&"interrupted".equals(st)&&id.equals(state.get("pendingId"))&&Boolean.TRUE.equals(state.get("enabled")))return;
        if(!"completed".equals(st)){reject(epoch,id,"interrupted".equals(st)?"interrupted":"failed");return;}
        try{verify(task,r);}catch(Exception invalid){reject(epoch,id,"failed");return;}
        // Only adopt an immutable second read from this phone, never the submit response.
        Map<String,Object> fresh=box.lookup(local,id);
        try{verify(task,fresh);require(str(r,"text").equals(str(fresh,"text")));}
        catch(Exception invalid){reject(epoch,id,"failed");return;}
        Map<String,Object> check=box.status(local);
        synchronized(store){
            if(!current(epoch,local)||!id.equals(store.turn().get("id")))return;
            if(!live()||!match(task,check)){reject(epoch,id,"interrupted");return;}
            if(store.result(id)==null)store.append(str(task,"reply"),"phone",str(fresh,"text"),id,"final",str(fresh,"source"));
            store.finishTurn(id);failure="";recovered="";stalled=false;
        }
    }
    void tick(){
        try{scan();}
        catch(Exception disconnected){synchronized(store){enabled=false;phase="checking";}}
    }
    public void close(){synchronized(store){closed=true;serial++;first="";}io.shutdownNow();stop.shutdown();}
}
