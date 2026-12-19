package io.xixi.go447.local;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import static io.xixi.go447.local.BowlJson.*;
import static io.xixi.go447.local.ScreenProtocol.*;

/** One new in-RAM identity, no history. Never passes through DailyInbox, DmStore or a model client. */
final class ScreenGo implements ScreenGate.Backend {
    static final String RUNTIME="0.3.0-rc.2";

    static String project(MemoryPack approved,String factId)throws Exception{
        require(approved!=null&&DailyInbox.text(approved.persona,4096));
        String memory="【已核定人设】"+json(approved.persona);
        if(!factId.isEmpty()){
            boolean found=false;
            for(MemoryPack.Entry entry:approved.entries){
                if(!entry.id.equals(factId))continue;
                require(!found&&entry.kind.equals("fact")&&DailyInbox.text(entry.body,2048));
                memory+="\n【本次获准事实】"+json(entry.body);found=true;
            }
            require(found);
        }
        textLimit(memory);return memory;
    }
    private final String session,grant,memory;
    private final PrivatePipe pipe;
    private final boolean simulation;
    private boolean used,prepared;
    private String firstId="";
    ScreenGo(PrivatePipe child,String sid,String gid,String memo,boolean simulated)throws Exception{
        textLimit(memo);session=sid;grant=gid;memory=memo;pipe=child;simulation=simulated;
    }
    public boolean simulated(){return simulation;}
    public boolean live(){return pipe.live();}
    public void close(){pipe.close();}
    private Map<String,Object> call(byte[] payload,BooleanSupplier active)throws Exception{
        try{
            require(active.getAsBoolean());
            Map<String,Object> response=pipe.send(payload);
            require(active.getAsBoolean());return response;
        }finally{clear(payload);}
    }
    private boolean preflight(String id,BooleanSupplier active)throws Exception{
        require(DailyInbox.uuid(id)&&!session.equals(id)&&!grant.equals(id));
        Map<String,Object> r=call(bytes(map("v",1,"op","preflight","sessionId",session,"requestId",id)),active);
        require(r.size()==9&&num(r,"v")==1&&session.equals(str(r,"sessionId"))&&id.equals(str(r,"requestId"))
            &&Target211.PROVIDER.equals(str(r,"provider"))&&Target211.MODEL.equals(str(r,"model"))
            &&Target211.RUNTIME.equals(str(r,"runtime"))&&num(r,"calls")==0);
        boolean ready="ready".equals(str(r,"state"))&&Boolean.TRUE.equals(r.get("image"));
        require(ready||"denied".equals(str(r,"state"))&&Boolean.FALSE.equals(r.get("image")));
        return ready;
    }
    boolean prepare(String scope,BooleanSupplier active)throws Exception{
        synchronized(this){
            require(firstId.isEmpty()&&live()&&Target211.SESSION.equals(scope));
            firstId=UUID.randomUUID().toString();
        }
        boolean ready=preflight(firstId,active);
        synchronized(this){
            prepared=Target211.SESSION.equals(scope)&&ready&&live()&&active.getAsBoolean();
            return prepared;
        }
    }
    public String ask(Frame frame,BooleanSupplier active)throws Exception{
        synchronized(this){require(prepared&&!used&&live());used=true;}
        String id=frame.id,digest=DailyInbox.hash(frame.text);
        require(!firstId.equals(id)&&preflight(id,active)&&live()&&active.getAsBoolean());
        pipe.arm(id,frame.text,frame.sha256);
        String host=null,user=null;long calls=0;
        byte[] submit=frame.submit(session,memory);
        frame.release();
        Map<String,Object> r=call(submit,active);
        for(;;){
            require(live()&&active.getAsBoolean()&&r.size()==17&&num(r,"v")==1);
            require(session.equals(str(r,"sessionId"))&&id.equals(str(r,"requestId"))&&digest.equals(str(r,"inputSha256")));
            require("go-screen".equals(str(r,"host"))&&Target211.PROVIDER.equals(str(r,"provider"))&&Target211.MODEL.equals(str(r,"model"))
                &&RUNTIME.equals(str(r,"runtime"))&&Boolean.FALSE.equals(r.get("hostVerified"))&&Boolean.FALSE.equals(r.get("modelVerified")));
            String state=str(r,"state"),h=str(r,"hostSessionId"),u=str(r,"userMessageId"),a=str(r,"assistantMessageId");
            String text=str(r,"text"),finish=str(r,"finish");
            long n=num(r,"calls");require(n>=calls&&n<=1);calls=n;
            require(DailyInbox.uuid(h)&&DailyInbox.uuid(u));
            Set<String> ids=new HashSet<>(Arrays.asList(session,grant,id,h,u));require(ids.size()==5);
            if(host==null){require("queued".equals(state)&&n==0);host=h;user=u;}
            else require(host.equals(h)&&user.equals(u));
            if("completed".equals(state)){
                require(calls==1&&"stop".equals(finish)&&DailyInbox.uuid(a)&&ids.add(a)
                    &&DailyInbox.text(text,4096)&&live()&&active.getAsBoolean());
                return text;
            }
            require("queued".equals(state)&&a.isEmpty()&&text.isEmpty()&&finish.isEmpty());
            Thread.sleep(200);
            require(live()&&active.getAsBoolean());
            r=call(bytes(map("v",1,"op","lookup","sessionId",session,"requestId",id)),active);
        }
    }
}
