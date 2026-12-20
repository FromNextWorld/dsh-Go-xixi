package io.xixi.go447.local;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.function.*;
import static io.xixi.go447.local.BowlJson.*;

/** Phone-owned journal and admission gate. The public API never creates an authorization. */
public final class DailyInbox {
    static final String MODEL=Target211.MODEL, RUNTIME=Target211.RUNTIME, PREVIOUS="0.2.2-rc.1", SOURCE="go-daily/deepseek-account/"+MODEL;
    static final String TREE=ScreenPin.TREE;
    static final long MAX=7*86400000L;
    final DailyJournal journal;
    final ToLongFunction<String> watermark,pairedUntil;
    final LongSupplier wall,elapsed;
    final BooleanSupplier installed;
    private final NavigableMap<Long,Map<String,Object>> order=new TreeMap<>();
    private final Map<String,Map<String,Object>> records=new HashMap<>();
    private String sid="",grant="",plugin="",fingerprint="",pending="",phase="OFF",issue="",host="";
    private long after=-1,until=-1;
    private boolean revoked,broken,priorBlocked,argonGrant;
    private DailyLink current;
    private MemoryVault memory;
    synchronized void attachMemory(MemoryVault m)throws Exception{
        require(m!=null&&memory==null&&current==null);memory=m;
    }
    synchronized byte[] memoryAction(String session,String op,byte[] data)throws Exception{
        require(memory!=null&&load(session)&&!priorBlocked&&pending.isEmpty());
        if("export".equals(op))return memory.publicKey(sid);
        if("install".equals(op)){require(current==null);memory.install(sid,data);}
        else if("on".equals(op)){require(current==null);memory.toggle(sid,true);}
        else if("off".equals(op)){
            memory.toggle(sid,false);
            if(current!=null)cut(false,"memory_off",false);
        }else require(false);
        return new byte[0];
    }
    synchronized Map<String,Object> inspectMemory(String session)throws Exception{
        require(memory!=null&&load(session));
        try{
            MemoryVault.State s=memory.verify(session);
            int n=0;
            for(Map<String,Object> r:order.values())if(MemorySearch.eligible(memory,sid,r)>0)n++;
            return map("verified",s.pack!=null,"enabled",s.enabled,"eligible",n,"count",s.pack==null?0:s.pack.entries.size(),
                "pending",!pending.isEmpty(),"online",current!=null);
        }catch(Exception bad){
            if(current!=null)cut(false,"memory_error",false);
            throw bad;
        }
    }

    DailyInbox(DailyJournal db,ToLongFunction<String> water,ToLongFunction<String> expires,BooleanSupplier check,
               LongSupplier clock,LongSupplier ticks){
        journal=db;watermark=water;pairedUntil=expires;installed=check;wall=clock;elapsed=ticks;
    }
    static boolean uuid(String s){return s!=null&&s.matches("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}");}
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static String hash(String s){
        try{return DailyPair.hex(DailyPair.sha(utf(s)));}catch(Exception e){throw new IllegalStateException();}
    }
    static boolean text(String s,int limit){
        return s!=null&&!s.isEmpty()&&s.length()<=limit&&s.indexOf(0)<0&&!s.matches("[\\s\\p{Z}\\p{Cf}]*")
            &&StandardCharsets.UTF_8.newEncoder().canEncode(s)&&utf(s).length<=limit;
    }
    private static String value(Map<String,Object> row,String field){return (String)row.get(field);}
    private static long number(Map<String,Object> row,String field){return ((Number)row.get(field)).longValue();}
    private static boolean done(Map<String,Object> r){return "completed".equals(r.get("state"));}
    private static boolean unresolved(Map<String,Object> r){
        return Arrays.asList("pending","queued","interrupted").contains(r.get("state"));
    }
    private void storageError(){
        broken=true;issue="storage";phase="FAILED";
        DailyLink old=current;current=null;if(old!=null)old.stop(false);
    }
    private boolean load(String session){
        if(broken||!uuid(session))return false;
        if(session.equals(sid))return true;
        if(current!=null)return false;
        try{
            List<String> names=journal.names(session,DailyJournal.NEW);
            sid=session;records.clear();order.clear();if(memory!=null)memory.forget();
            after=until=-1;pending=issue=grant=plugin=fingerprint=host="";phase="OFF";revoked=priorBlocked=argonGrant=false;
            if(!names.isEmpty()){
            Map<String,Object> a=journal.read(session,"grant");
            require(sid.equals(str(a,"sessionId"))&&uuid(str(a,"grantId"))&&num(a,"v")==1);
            grant=str(a,"grantId");after=num(a,"afterSeq");until=num(a,"untilMs");
            require(a.get("revoked") instanceof Boolean);
            argonGrant=Argon.CHOICE.equals(str(a,"target"));
            boolean exact=argonGrant?Argon.pinned(str(a,"tree"))&&Argon.SCOPE.equals(str(a,"scope")):
                Target211.pinned(str(a,"tree"))&&Target211.matches(str(a,"target"))&&Target211.TEXT.equals(str(a,"scope"));
            revoked=Boolean.TRUE.equals(a.get("revoked"))||!exact||!RUNTIME.equals(str(a,"runtime"));
            plugin=str(a,"plugin");fingerprint=str(a,"phone");
            require(revoked||plugin.matches("[a-f0-9]{64}")&&fingerprint.matches("[a-f0-9]{64}"));
            phase=revoked?"REVOKED":"PAUSED";issue=revoked?"revoked":"restart";
            }
            for(int era:new int[]{DailyJournal.OLD,DailyJournal.MEM,DailyJournal.NEW}){
              boolean prior=era!=DailyJournal.NEW;
              List<String> files=prior?journal.names(session,era):names;
              if(prior&&!files.isEmpty()){
                Map<String,Object> a=journal.read(session,"grant",era);
                require(sid.equals(str(a,"sessionId"))&&uuid(str(a,"grantId"))&&num(a,"v")==1);
              }
              for(String id:files){
                if(id.equals("grant"))continue;
                require(!records.containsKey(id));
                Map<String,Object> row=journal.read(sid,id,era);
                require(id.equals(str(row,"requestId"))&&sid.equals(str(row,"sessionId"))&&uuid(str(row,"grantId")));
                require(hash(str(row,"input")).equals(str(row,"inputSha256"))&&num(row,"seq")>0);
                if(done(row)){checkSaved(row);require((prior?PREVIOUS:RUNTIME).equals(str(row,"runtime")));}
                require(order.put(num(row,"seq"),row)==null);
                records.put(id,row);
                if(unresolved(row)&&(prior||!grant.equals(row.get("grantId"))||revoked)){
                    priorBlocked=true; // Leave the persisted file and any old Direct marker untouched.
                }
                if(!prior&&grant.equals(row.get("grantId"))){
                    String h=str(row,"hostSessionId");
                    if(!h.isEmpty())require(uuid(h)&&!duplicate(id,h));
                    if(unresolved(row)&&!revoked){
                        require(pending.isEmpty());pending=id;
                        row.put("state","interrupted");row.put("issue","restart");
                    }
                }
              }
            }
            if(!pending.isEmpty()&&number(records.get(pending),"submits")==0)end("failed","not_sent");
            return true;
        }catch(Exception error){storageError();return false;}
    }
    static void checkSaved(Map<String,Object> r)throws Exception{
        String answer=str(r,"text");
        boolean argon=Argon.SOURCE.equals(str(r,"source"));
        if(argon){require(Argon.MODEL.equals(str(r,"model"))&&RUNTIME.equals(str(r,"runtime")));Argon.check(r,true);}
        else require(SOURCE.equals(str(r,"source"))&&MODEL.equals(str(r,"model"))&&!r.containsKey("declared")&&!r.containsKey("level"));
        require(text(answer,8000)&&answer.length()<=2000&&"stop".equals(str(r,"finish"))&&num(r,"calls")==1
            &&num(r,"saves")==1&&num(r,"submits")==1
            &&(RUNTIME.equals(str(r,"runtime"))||PREVIOUS.equals(str(r,"runtime")))&&Boolean.FALSE.equals(r.get("hostVerified"))&&Boolean.FALSE.equals(r.get("modelVerified"))
            &&hash(answer).substring(0,16).equals(str(r,"answerSha16")));
        Set<String> distinct=new HashSet<>();
        for(String f:new String[]{"requestId","sessionId","grantId","hostSessionId","userMessageId","assistantMessageId"})
            require(uuid(str(r,f))&&distinct.add(str(r,f)));
    }
    private void metadata()throws Exception{
        journal.write(sid,"grant",map("v",1,"sessionId",sid,"grantId",grant,"afterSeq",after,"untilMs",until,
            "tree",argonGrant?RuntimeLock.ARGON:TREE,"scope",argonGrant?Argon.SCOPE:Target211.TEXT,"target",argonGrant?Argon.CHOICE:Target211.CHOICE,"runtime",RUNTIME,"plugin",revoked?"":plugin,"phone",revoked?"":fingerprint,"revoked",revoked));
    }
    private void persist(Map<String,Object> row)throws Exception {
        String id=str(row,"requestId");journal.write(sid,id,row);
        records.put(id,row);order.put(num(row,"seq"),row);
    }
    private void end(String state,String why){
        if(pending.isEmpty())return;
        try{
            Map<String,Object> row=new LinkedHashMap<>(records.get(pending));
            row.put("state",state);row.put("issue",why);
            persist(row);if(!"interrupted".equals(state))pending="";
        }catch(Exception e){storageError();}
    }
    private void cut(boolean remove,String why,boolean uncertain){
        DailyLink old=current;current=null;
        if(old!=null)old.stop(remove);
        if(remove)revoked=true;
        phase=revoked?"REVOKED":("expired".equals(why)?"EXPIRED":"PAUSED");issue=why;
        try{if(remove&&!grant.isEmpty())metadata();}catch(Exception e){storageError();return;}
        if(!pending.isEmpty()){
            boolean spent=number(records.get(pending),"submits")==1;
            end(uncertain&&spent?"interrupted":"cancelled",why);
        }
    }
    private void refresh(){
        DailyLink l=current;
        if(l!=null&&!l.allowed())cut(false,l.expired()?"expired":"scope_lost",false);
        if(current==null&&!grant.isEmpty()&&!revoked&&!broken&&wall.getAsLong()>=until&&!"EXPIRED".equals(phase))
            cut(false,"expired",false);
    }
    private boolean online(){return current!=null&&"READY".equals(phase)&&current.live();}
    private Map<String,Object> fields(String session){
        boolean own=session!=null&&session.equals(sid)&&!broken;
        return map("v",1,"sessionId",session==null?"":session,"grantId",own?grant:"","afterSeq",own?after:-1,"untilMs",own?until:-1);
    }
    synchronized String projected(String session)throws Exception {
        require(idleForScreen(session)&&memory!=null);
        MemoryVault.State state=memory.verify(session);
        require(state.enabled&&state.pack!=null);
        return ScreenGo.project(state.pack,"");
    }
    synchronized void logout(){if(!sid.isEmpty())cut(true,"revoked",false);}
    synchronized boolean idleForScreen(String session){
        if(!load(session))return false;
        refresh();
        return !broken&&!priorBlocked&&pending.isEmpty()&&current==null&&pairedUntil.applyAsLong(session)>wall.getAsLong();
    }
    public synchronized Map<String,Object> status(String session){
        boolean own=load(session);
        if(own)refresh();
        Map<String,Object> m=fields(session);
        m.putAll(map("argon",own&&argonGrant,"enabled",own&&online(),"priorBlocked",own&&priorBlocked,"resumeOnRestart",false,"pendingId",own?pending:"",
            "interrupted",own&&!pending.isEmpty()&&"interrupted".equals(records.get(pending).get("state")),
            "phase",own?phase:"OFF","issue",broken?"storage":own?issue:"session","revoked",own&&revoked));
        return Collections.unmodifiableMap(m);
    }
    private Map<String,Object> blank(String session,String id,long seq,String state,String reason){
        Map<String,Object> r=fields(session);
        r.putAll(map("requestId",id==null?"":id,"seq",seq,"state",state,"text","","source","","model","","runtime","",
            "finish","","submits",0,"calls",0,"saves",0,"answerSha16","","inputSha256","","issue",reason,
            "hostVerified",false,"modelVerified",false));
        return r;
    }
    private Map<String,Object> view(Map<String,Object> r){
        Map<String,Object> m=new LinkedHashMap<>(r);
        for(String k:new String[]{"input","hostSessionId","userMessageId","assistantMessageId","requestSha256"})m.remove(k);
        return Collections.unmodifiableMap(m);
    }
    public synchronized Map<String,Object> lookup(String session,String id){
        if(!uuid(id)||!load(session))return blank(session,id,-1,"invalid",broken?"storage":"session");
        refresh();
        Map<String,Object> r=records.get(id);
        if(r==null)return blank(session,id,-1,"not_found","unknown");
        if(broken)return blank(session,id,-1,"failed","storage");
        return view(r);
    }
    public synchronized Map<String,Object> receive(String session,long seq,String id,String input){
        if(!uuid(id)||!load(session)||!text(input,4096)||seq<=0||id.equals(session)||id.equals(grant))
            return blank(session,id,seq,"invalid",broken?"storage":"input");
        refresh();
        Map<String,Object> prev=records.get(id);
        if(prev!=null)return seq==number(prev,"seq")&&input.equals(prev.get("input"))?view(prev):
            blank(sid,id,seq,"conflict","id_changed");
        if(!online())return blank(sid,id,seq,"unavailable",issue.isEmpty()?"approval_required":issue);
        if(seq<=after||!order.isEmpty()&&seq<=order.lastKey()||seq>watermark.applyAsLong(sid))
            return blank(sid,id,seq,"rejected","watermark");
        if(!pending.isEmpty())return blank(sid,id,seq,"busy","one_at_a_time");
        Map<String,Object> r=blank(sid,id,seq,"pending","");
        r.putAll(map("input",input,"inputSha256",hash(input),"hostSessionId","","userMessageId","","assistantMessageId",""));
        try{persist(r);pending=id;notifyAll();return view(r);}
        catch(Exception e){storageError();return blank(sid,id,seq,"failed","storage");}
    }
    public synchronized Map<String,Object> pause(String session){
        if(load(session))cut(false,"paused",false);
        return status(session);
    }
    public synchronized Map<String,Object> revoke(String session){
        if(load(session))cut(true,"revoked",false);
        return status(session);
    }

    // A phone UI action is required for both first pairing and manual resumption.
    synchronized DailyLink begin(String session,long mark,long requested,KeyPair phone,String tree,int port,String choice)throws Exception{
        require(Target211.matches(choice)&&Target211.pinned(tree));
        return beginSelected(session,mark,requested,phone,port,Account.current());
    }
    synchronized DailyLink beginArgon(String session,long mark,long cap,KeyPair phone,String key,
                                    boolean basis,boolean off,boolean content)throws Exception{
        require(Argon.pinned(RuntimeLock.ARGON)&&idleForScreen(session)&&watermark.applyAsLong(session)==mark);
        long end=Math.min(wall.getAsLong()+Argon.MAX,Math.min(cap,pairedUntil.applyAsLong(session)));
        Account.Epoch epoch=Account.approve(key,end-wall.getAsLong(),basis,off,content);
        try{return beginSelected(session,mark,Math.min(end,epoch.until),phone,0,epoch);}
        catch(Exception denied){Account.forget(epoch);throw denied;}
    }
    private DailyLink beginSelected(String session,long mark,long requested,KeyPair phone,int port,Account.Epoch selected)throws Exception{
        require(selected!=null&&selected.live()&&load(session)&&current==null&&!broken&&!priorBlocked&&installed.getAsBoolean());
        require(mark>=0&&watermark.applyAsLong(session)==mark);
        try{require(memory!=null&&memory.active(sid).enabled);}
        catch(Exception unavailable){issue="memory_error";throw unavailable;}
        refresh();
        long cap=pairedUntil.applyAsLong(session),now=wall.getAsLong();
        require(pending.isEmpty()&&selected.live());
        boolean resume=!selected.argon&&!argonGrant&&!grant.isEmpty()&&!revoked&&until>now&&!"EXPIRED".equals(phase)&&plugin.equals(selected.pin());
        long end=resume?until:requested;
        require(end>now&&end<=now+MAX&&end<=cap&&end<=requested);
        String fp=DailyPair.hex(DailyPair.sha(phone.getPublic().getEncoded()));
        if(resume)require(fp.equals(fingerprint)&&mark>=after);
        String g=resume?grant:UUID.randomUUID().toString();
        DailyLink link=new DailyLink(this,phone,session,g,mark,end,resume?plugin:"",port,selected);
        phase="CONNECT";issue="";current=link;link.start();return link;
    }
    synchronized DailyLink connection(String session){return sid.equals(session)?current:null;}
    synchronized void bound(DailyLink l,boolean rotating)throws Exception{
        require(current==l&&l.live());
        if(!rotating){
            require(watermark.applyAsLong(sid)==l.mark&&pairedUntil.applyAsLong(sid)>=l.until);
            if(!grant.equals(l.grant)){require(pending.isEmpty());host="";}
            argonGrant=l.argon;grant=l.grant;after=l.mark;until=l.until;plugin=l.pin;fingerprint=l.fingerprint;revoked=false;
            try{metadata();}catch(Exception e){storageError();throw e;}
        }else require(grant.equals(l.grant)&&until==l.until&&plugin.equals(l.pin)&&fingerprint.equals(l.fingerprint));
        require(l.live());phase="READY";issue="";
    }
    synchronized void rotate(DailyLink l)throws Exception{
        require(current==l&&l.allowed());phase="ROTATING";
    }
    synchronized void lost(DailyLink l,String why,boolean removed,boolean interrupted){
        if(current==l)cut(removed,why,interrupted);
    }
    private List<Object> history(){
        LinkedList<Object> list=new LinkedList<>();int total=0;
        for(Map<String,Object> row:order.descendingMap().values()){
            if(!done(row)||!grant.equals(row.get("grantId")))continue;
            if(!(argonGrant?Argon.SOURCE:SOURCE).equals(row.get("source")))continue;
            String q=value(row,"input"),a=value(row,"text");
            total+=utf(q).length+utf(a).length;
            if(total>16384||list.size()==4)break;
            list.addFirst(map("requestId",value(row,"requestId"),"text",q,"answer",a));
        }
        return list;
    }
    synchronized Map<String,Object> take(DailyLink l)throws Exception{
        if(current!=l||!online()||pending.isEmpty())return null;
        Map<String,Object> row=new LinkedHashMap<>(records.get(pending));
        require(grant.equals(row.get("grantId"))&&unresolved(row));
        boolean first=num(row,"submits")==0;
        Map<String,Object> q=map("v",1,"op",first?"submit":"lookup","sessionId",sid,"requestId",pending);
        if(first){
            require(num(row,"seq")>after&&watermark.applyAsLong(sid)>=num(row,"seq"));
            List<Object> h=history();
            q.put("text",str(row,"input"));q.put("history",h);q.put("memory","");
            try{
                String context=Argon.context(l.argon,memory,sid,grant,str(row,"input"),h,order.values(),65536-bytes(q).length+2);
                q.put("history",MemorySearch.visibleHistory(str(row,"input"),h));
                q.put("memory",context);
                byte[] encoded=bytes(q);
                try{
                    require(encoded.length<=65536&&text(context,MemorySearch.LIMIT));
                    row.put("requestSha256",MemoryPack.sha(encoded));
                }finally{Arrays.fill(encoded,(byte)0);}
            }catch(Exception denied){invalid(l,"memory_error");return null;}
            require(online()&&l==current&&watermark.applyAsLong(sid)>=num(row,"seq"));
            row.put("state","queued");row.put("submits",1);
            try{persist(row);}catch(Exception e){storageError();throw e;}
        }
        return q;
    }
    synchronized boolean admissible(DailyLink l,String id){
        return !broken&&l==current&&pending.equals(id)&&online();
    }
    private boolean duplicate(String key,String id){
        for(Map<String,Object> x:records.values()){
            if(key.equals(x.get("requestId")))continue;
            if(id.equals(x.get("userMessageId"))||id.equals(x.get("assistantMessageId"))||
               id.equals(x.get("requestId"))||id.equals(x.get("hostSessionId")))return true;
        }
        return false;
    }
    synchronized void response(DailyLink l,String id,Map<String,Object> r)throws Exception{
        require(admissible(l,id));
        Map<String,Object> row=new LinkedHashMap<>(records.get(id));
        require(argonGrant==l.argon);
        if(l.argon)Argon.check(r,"completed".equals(r.get("state")));
        require(r.size()==(l.argon?19:17)&&num(r,"v")==1&&sid.equals(str(r,"sessionId"))&&id.equals(str(r,"requestId"))
            &&"go-daily".equals(str(r,"host"))&&(l.argon?Argon.PROVIDER:Target211.PROVIDER).equals(str(r,"provider"))
            &&(l.argon?Argon.MODEL:MODEL).equals(str(r,"model"))&&RUNTIME.equals(str(r,"runtime"))
            &&Boolean.FALSE.equals(r.get("hostVerified"))&&Boolean.FALSE.equals(r.get("modelVerified")));
        String state=str(r,"state"),h=str(r,"hostSessionId"),u=str(r,"userMessageId"),a=str(r,"assistantMessageId");
        String body=str(r,"text"),finish=str(r,"finish"),digest=str(r,"inputSha256");
        long calls=num(r,"calls");
        require(calls>=0&&calls<=1);
        if(!"completed".equals(state)){
            require(body.isEmpty()&&finish.isEmpty()&&a.isEmpty());
            if(!"queued".equals(state)){
                require(Arrays.asList("cancelled","failed","unavailable","not_found","busy","conflict").contains(state));
                if(!digest.isEmpty())require(digest.equals(row.get("inputSha256")));
                row.put("calls",Math.max(calls,num(row,"calls")));
                row.put("state","cancelled".equals(state)?"cancelled":"failed");
                row.put("issue",state);issue=state;
                persist(row);pending="";return;
            }
        }
        require(digest.equals(row.get("inputSha256"))&&calls>=num(row,"calls"));
        require(uuid(h)&&uuid(u)&&new HashSet<>(Arrays.asList(h,u,sid,id,grant)).size()==5&&!duplicate(id,u));
        require(str(row,"hostSessionId").isEmpty()||h.equals(row.get("hostSessionId")));
        require(!duplicate(id,h));
        require(str(row,"userMessageId").isEmpty()||str(row,"userMessageId").equals(u));
        host=h;row.put("hostSessionId",h);row.put("userMessageId",u);row.put("calls",calls);
        if("queued".equals(state)){
            if(!row.equals(records.get(id)))persist(row);
            return;
        }
        require("completed".equals(state)&&num(row,"saves")==0&&!duplicate(id,a));
        if(l.argon)row.putAll(map("declared",str(r,"declared"),"level",str(r,"level")));
        row.putAll(map("text",body,"finish",finish,"source",l.argon?Argon.SOURCE:SOURCE,"runtime",RUNTIME,"model",l.argon?Argon.MODEL:MODEL,
            "state","completed","saves",1,"assistantMessageId",a,"answerSha16",hash(body).substring(0,16),"issue",""));
        checkSaved(row);
        require(admissible(l,id)&&watermark.applyAsLong(sid)>=num(row,"seq"));
        try{persist(row);}catch(Exception failure){storageError();throw failure;}
        pending="";issue="";
    }
    synchronized void invalid(DailyLink l,String reason){
        if(l==current){end("failed",reason);cut(false,reason,false);}
    }
}
