package io.xixi.go447;

import java.io.*;
import java.net.*;
import java.util.*;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;
import static io.xixi.go447.DmCore.*;

/** One lane per endpoint. A stale socket may not acknowledge or append across a stop. */
final class Engine implements Runnable {
    private final boolean pc;
    private final DmStore store;
    private final Route.Transport network;
    private Route offer;
    private long generation,offerEnd,deadline,renewEnd;
    private boolean serving,peer12,closing,remoteSeen;
    private String signal="",channelNote="";
    private PhonePort hooks;
    private Map<String,Object> remote=map();
    private static final String EXT="direct362/2";
    private boolean foreground,closed,online,missing,approved;
    private String sas="",note="等待配对";
    private final List<Closeable> handles=new ArrayList<>();
    private long accepted,waitingVersion;
    private int delivered;
    private Out queued;
    private List<Map<String,Object>> rows=new ArrayList<>();
    private static long now(){return System.nanoTime()/1000000L;}
    Engine(boolean pc,DmStore store,Route.Transport net){
        this.pc=pc;this.store=store;network=net;
        if(store.current()!=null){setDeadline();note="等待对方打开文字端…";}
    }
    private void setDeadline(){deadline=now()+Math.max(0,store.current().until-System.currentTimeMillis());}
    private boolean armed(){return store.enabled()&&(store.lasting()||now()<deadline);}
    private boolean renewing(){return renewEnd>now()&&store.current()!=null&&!store.paused();}
    private boolean live(){return !closed&&!store.broken()&&(foreground||serving&&store.background())&&
        (renewEnd!=0?renewing():armed()||foreground&&offer!=null&&now()<offerEnd);}
    synchronized void attach(PhonePort port){if(pc||hooks!=null)throw new IllegalStateException();hooks=port;}
    synchronized DmStore phoneStore()throws Exception{require(!pc&&!closed);return store;}
    synchronized void service(boolean on){
        serving=on;if(!foreground&&!on)end();notifyAll();
    }
    synchronized void keepAway(boolean on)throws Exception{
        require(!pc&&foreground);store.background(on);if(!on)service(false);
    }
    synchronized void cancelOffer(){end();offer=null;renewEnd=0;note="操作已取消";}
    synchronized void renew()throws Exception{
        require(foreground&&!closed&&!store.paused()&&store.current()!=null&&!store.broken()&&(!store.lasting()||!online));
        end();renewEnd=now()+180000;note="等待另一端确认长期配对…";notifyAll();
    }

    // One optional phone capability. Never enables generic photos, invokes hooks or uses an engine grant.
    private Creation creative;
    private boolean creativePeer;
    // Never infer a creative grant from the text pairing. A local, single-use object cannot come over DmWire.
    private Object creativeTicket;
    private long creativeTicketEnd,creativeWindowEnd;
    private boolean creativeEligible(){
        return !Creation.HOME.isEmpty()&&!pc&&foreground&&peer12&&online&&live()&&!closing&&!renewing()&&store.creativeIdle();
    }
    synchronized Object creativeOffer()throws Exception{
        require(creativeEligible()&&!creativeArmed());
        creativeTicketEnd=now()+90000L;return creativeTicket=new Object();
    }
    synchronized void creativeAllow(Object ticket)throws Exception{
        require(ticket!=null&&ticket==creativeTicket);
        creativeTicket=null;require(now()<creativeTicketEnd&&creativeEligible());
        creativeWindowEnd=now()+600000L;
    }
    synchronized boolean creativeArmed(){return creativeLane();}
    synchronized void creativeClose(){creativeStop();}
    private boolean creativeLane(){
        if(creativeWindowEnd==0)return false;
        if(now()<creativeWindowEnd&&creativeEligible())return true;
        creativeStop();return false;
    }
    synchronized boolean creativeAvailable(){return creativePeer&&creativeLane();}
    private Creation authority()throws Exception{
        require(creativeAvailable());
        if(creative==null)creative=new Creation(store);
        return creative;
    }
    synchronized Map<String,Object> creativeReview()throws Exception{
        require(foreground);return authority().inspect();
    }
    synchronized Map<String,Object> creativeDecision(Map<String,Object> seen,boolean allow)throws Exception{
        require(foreground);return authority().decide(seen,allow);
    }
    synchronized Map<String,Object> creativeTurn(String room,String text)throws Exception{
        require(foreground);return authority().fromTurn(room,text,Creation.LOCAL_RULES);
    }
    synchronized Map<String,Object> creativeSuggest(String room,String latest,String pick)throws Exception{
        require(foreground);return authority().suggest(room,latest,pick);
    }
    synchronized void creativeLeave(){if(creative!=null)creative.endReview();}
    private void creativeStop(){
        creativePeer=false;creativeTicket=null;creativeTicketEnd=creativeWindowEnd=0;
        if(creative!=null)creative.clear();
    }
    private Map<String,Object> creativeFrame(Map<String,Object> q){
        try{
            if("create-cap".equals(q.get("op"))){
                require(creativeLane()&&q.size()==3&&Creation.CAP.equals(q.get("creation"))&&Creation.SCOPE.equals(q.get("scope")));
                creativePeer=true;return map("ok",true,"creation",Creation.CAP,"scope",Creation.SCOPE);
            }
            if("propose".equals(q.get("action")))require(foreground);
            return authority().receive(q);
        }catch(Exception rejected){return map("ok",false,"error","CREATIVE_DENIED");}
    }

    private void end(){
        creativeStop();
        generation++;photoPeer=false;photoOut=null;online=false;peer12=false;remote=map();approved=missing=false;sas="";queued=null;signal="";
        for(Closeable c:handles)try{c.close();}catch(Exception ignored){}
        handles.clear();notifyAll();
    }
    synchronized void foreground(boolean value){
        if(value==foreground)return;
        foreground=value;
        if(!value)creativeStop();
        if(!value){offer=null;renewEnd=0;
            if(!serving||!store.background()){end();note="页面已离开，未开启离页收发";}}
        else{if(store.current()!=null)note="等待对方打开文字端…";notifyAll();}
    }
    synchronized void shutdown(){closed=true;offer=null;end();}
    synchronized void pair(Route r)throws Exception{
        require(foreground&&!closed&&offer==null&&store.current()==null&&!store.broken());
        end();offer=r;offerEnd=now()+300000;note=pc?"等手机输入连接码…":"正在连接电脑…";notifyAll();
    }
    synchronized void approve(String digits)throws Exception{
        require(offer!=null&&live()&&!sas.isEmpty()&&sas.equals(digits)&&!approved);
        approved=true;note="等待另一端确认…";notifyAll();
    }
    // Only an authenticated channel can signal a stop. The local action never depends on a reply.
    synchronized boolean stopFromComputer(boolean revoke)throws Exception{
        require(pc&&!closing);closing=true;remoteSeen=false;
        try{
            if(online&&peer12){
                signal=revoke?"revoke":"pause";notifyAll();
                long t=now()+2200;
                while(online&&!signal.isEmpty()&&now()<t)wait(Math.max(1,t-now()));
            }
            return remoteSeen;
        }finally{
            closing=false;
            if(revoke)revoke();else pause(true);
        }
    }
    synchronized void pause(boolean value)throws Exception{
        end();offer=null;renewEnd=0;
        if(store.current()!=null){if(value&&hooks!=null)hooks.cancel(false);store.pause(value);}
        note=value?"已停止连接":"正在重新连接…";notifyAll();
    }
    synchronized void revoke()throws Exception{
        end();offer=null;renewEnd=0;rows=new ArrayList<>();accepted=waitingVersion=delivered=0;
        if(store.current()!=null&&hooks!=null)hooks.cancel(true);
        store.revoke();note="本机已撤销，请在另一端也点撤销";notifyAll();
    }
    synchronized void abandon()throws Exception{
        require(pc&&live()&&online&&missing);store.clear(store.pending());
        waitingVersion=0;missing=false;note="已放弃这条未送达的消息，草稿保留";
    }
    static String rainbow(String id)throws Exception{
        require(uuid(id));return "请用一句话说明雨后为什么会有彩虹。题号"+id.substring(0,8);
    }
    synchronized TextPort phonePort()throws Exception{
        require(!pc&&armed());return new TextPort(store,null);
    }
    synchronized void send(String body,long revision,String reserved)throws Exception{
        submit(body,revision,reserved,"");
    }
    synchronized void submit(String body,long revision,String reserved,String scope)throws Exception{
        require(!closing&&online&&live()&&armed());DmStore.text(body);
        if(!scope.isEmpty())require(pc&&reserved==null&&scope.equals(scope())&&utf(body).length<=4096);
        if(!pc){
            phonePort().sendManual(body);accepted=revision;notifyAll();return;
        }
        require(queued==null&&(store.pending().isEmpty()||missing));
        String id=missing?store.pending():(reserved==null?UUID.randomUUID().toString():reserved);
        if(reserved!=null)require(id.equals(reserved)&&body.equals(rainbow(id)));
        Out o=new Out(id,body,revision);
        store.stage(o.id,o.body,scope);queued=o;channelNote="";waitingVersion=revision;missing=false;notifyAll();
    }
    private Map<String,Object> summary(){return pc?remote:hooks==null?map():hooks.snapshot();}
    private String scope(){
        Map<String,Object> s=summary();Object grant=s.get("grantId");
        return store.lasting()&&Boolean.TRUE.equals(s.get("ready"))&&grant instanceof String&&uuid((String)grant)?(String)grant:"";
    }
    final class View {
        final boolean longTerm=store.lasting(),renewing=renewing(),background=store.background(),service=serving;
        final Map<String,Object> summary=summary();
        final String daily=scope(),savedText=store.pendingText(),savedGrant=store.pendingGrant();
        final boolean asked=Boolean.TRUE.equals(summary.get("enabled")),waiting=Boolean.TRUE.equals(summary.get("waiting"));
        final String phase=String.valueOf(summary.get("phase"));
        final String dailyLabel="recover".equals(phase)?"请在手机恢复，原号只查不补发":waiting?"手机正在核对原号":
            "stopped".equals(phase)?"问答已暂停":"interrupted".equals(phase)?"上条已中断，未补发":
            "failed".equals(phase)?"上条未取得有效终答":"checking".equals(phase)?"问答核验中":
            !daily.isEmpty()?"手机问答已就绪":asked?"问答等待连接":"仅手输";
        final boolean paired=store.current()!=null,active=offer!=null,paused=store.paused();
        final boolean expired=paired&&(!store.current().valid(System.currentTimeMillis())||!longTerm&&now()>=deadline);
        final boolean connected=online&&live(),pending=!store.pending().isEmpty(),absent=missing;
        final boolean canSend=connected&&!closing&&(!pending||absent),confirmed=approved,fault=store.broken();
        final String digits=sas, code=active?offer.locator():"";
        final String peer=paired?(pc?store.current().route.phone:store.current().route.pc):"";
        final long until=paired?store.current().until:0,ack=accepted;
        final int through=delivered;
        final String status=fault?"本地保存失败，已停用":renewing?"等另一端确认长期使用，暂不收发":paused?"已暂停，请在两端核对并点继续":expired?"旧许可到期，双方可原位续期":
            connected&&pending?(absent?"手机未收到，保留原文可按原号重发":"正在按原号核对手机收件…"):
            connected?"已连接 · "+dailyLabel:note;
        final String hint=channelNote;
        final List<Map<String,Object>> messages;
        View()throws Exception{messages=pc?rows:store.page(Math.max(0,store.size()-80),80);}
    }
    synchronized View view()throws Exception{return new View();}
    private final class Lane implements Route.Guard,DmWire.Gate {
        final long gen;
        final Route route;
        final Grant prior;
        final boolean renewing;
        Socket socket;
        Lane(){gen=generation;prior=store.current();route=prior!=null?prior.route:offer;renewing=renewing();}
        public void check()throws Exception{
            synchronized(Engine.this){require(generation==gen&&live());}
        }
        public void track(Closeable c)throws Exception{
            synchronized(Engine.this){
                try{check();handles.add(c);}catch(Exception e){c.close();throw e;}
            }
        }
        public void verify()throws Exception{check();require(network.valid(route,socket));check();}
        public void confirm(String digits)throws Exception{
            synchronized(Engine.this){
                check();require(prior==null&&route==offer);
                sas=digits;note="两屏数字相同才能同意";
                long expiry=Math.min(offerEnd,now()+120000);
                while(!approved){
                    check();long left=expiry-now();require(left>0);Engine.this.wait(Math.min(500,left));
                }
                check();require(now()<expiry);
            }
            verify();
        }
        public void bind(Grant grant)throws Exception{
            verify();
            synchronized(Engine.this){
                check();require(approved&&route==offer&&grant.route==route);
                store.bind(grant);setDeadline();offer=null;sas="";approved=false;
            }
        }
        void connect()throws Exception{
            socket=network.open(route,this);check();
            try(Socket s=socket;DmWire w=new DmWire(s,pc,this)){
                w.hello(route,prior,renewing);
                synchronized(Engine.this){
                    check();
                    if(renewing){require(renewing());store.renew(prior.id);renewEnd=0;}
                    require(armed());online=true;note="已连接";
                }
                if(pc)computer(w);else phone(w);
            }
        }
        void phone(DmWire w)throws Exception{
            for(;;){
                Map<String,Object> q=w.read(),r;
                boolean stop=false,unlink=false;
                synchronized(Engine.this){
                    check();String op=str(q,"op");
                    if("history".equals(op)){
                        if(q.containsKey("ext")){
                            require(EXT.equals(q.remove("ext")));require(q.get("retain") instanceof Boolean);
                            if(Boolean.TRUE.equals(q.remove("retain")))store.peerConsent();
                            peer12=true;
                        }
                        r=answer(store,q);delivered=Math.max(delivered,(int)num(q,"afterSeq"));
                        r.put("ext",EXT);r.put("retain",store.opted());r.put("daily",summary());
                        if(creativeLane()){
                            r.put("creation",Creation.CAP);r.put("creativeScope",Creation.SCOPE);
                            if(!creativePeer)r.put("creativeHandshake",true);
                            if(creativePeer&&creative!=null)r.put("creativeNotice",creative.notice());
                        }
                    }else if("create-cap".equals(op)||Creation.CAP.equals(op)){
                        r=creativeFrame(q);
                    }else if("photo-cap".equals(op)){
                        require(false);
                        photoPeer=true;r=map("ok",true,"media",Picture.CAP);
                    }else if("photo".equals(op)){
                        require(photos()&&q.size()==3);
                        String id=str(q,"clientMessageId");require(uuid(id));
                        r=map("ok",true,"message",store.putPicture(id,"pc",str(q,"data")));
                    }else if("photo-read".equals(op)){
                        require(photos()&&q.size()==2);
                        String id=str(q,"clientMessageId");require(uuid(id));
                        String data="";
                        try{data=store.picture(id);}catch(Exception unavailable){}
                        r=data.isEmpty()?map("ok",false,"error","NO_IMAGE"):map("ok",true,"clientMessageId",id,"data",data);
                    }else if("ask".equals(op)){
                        require(peer12&&hooks!=null&&store.lasting());
                        r=hooks.receive(q);
                    }else if("stop".equals(op)){
                        require(peer12&&q.size()==2);
                        String mode=str(q,"mode");unlink="revoke".equals(mode);require(unlink||"pause".equals(mode));
                        if(hooks!=null)hooks.cancel(unlink);stop=true;r=map("ok",true);
                    }else r=answer(store,q);
                }
                try{w.write(r);}finally{
                    if(stop)synchronized(Engine.this){
                        if(generation==gen){
                            end();
                            if(unlink){store.revoke();accepted=waitingVersion=delivered=0;note="电脑已解除配对，原记录保留在本机";}
                            else{store.pause(true);note="电脑已暂停，请在两端点继续";}
                        }
                    }
                }
                if(stop)return;
            }
        }
        private void acknowledge(String id,Map<String,Object> response)throws Exception{
            synchronized(Engine.this){
                check();require(id.equals(store.pending()));receipt(store,response);
                store.clear(id);missing=false;accepted=waitingVersion;waitingVersion=0;
            }
        }
        void computer(DmWire w)throws Exception{
            History history=new History();
            boolean advertise=false,media=false;Map<String,String> cache=new HashMap<>();
            for(;;){
                Out send;String checkId,mode,grant,payload;
                synchronized(Engine.this){
                    check();send=queued;queued=null;payload=photoOut;photoOut=null;checkId=missing?"":store.pending();mode=signal;grant=store.pendingGrant();
                }
                if(!mode.isEmpty()){
                    w.write(map("op","stop","mode",mode));Map<String,Object> stop=w.read();
                    synchronized(Engine.this){check();remoteSeen=Boolean.TRUE.equals(stop.get("ok"));signal="";Engine.this.notifyAll();}
                    return;
                }
                if(send!=null){
                    Map<String,Object> req=map("op",grant.isEmpty()?"send":"ask","clientMessageId",send.id,"text",send.body);
                    if(!grant.isEmpty())req.put("grantId",grant);
                    if(payload!=null){
                        require(grant.isEmpty()&&media&&Picture.note(payload).equals(send.body));
                        req=map("op","photo","clientMessageId",send.id,"data",payload);
                    }
                    w.write(req);Map<String,Object> reply=w.read();
                    if(!grant.isEmpty()&&Boolean.FALSE.equals(reply.get("ok"))&&"NOT_ARMED".equals(reply.get("error"))){
                        synchronized(Engine.this){check();store.clear(send.id);waitingVersion=0;channelNote="手机问答未就绪，本条未发出";}
                    }else acknowledge(send.id,reply);
                }else if(!checkId.isEmpty()){
                    w.write(map("op","lookup","clientMessageId",checkId));
                    Map<String,Object> r=w.read();
                    if(Boolean.FALSE.equals(r.get("ok"))&&"NOT_FOUND".equals(r.get("error"))){
                        synchronized(Engine.this){check();require(checkId.equals(store.pending()));missing=true;}
                    }else acknowledge(checkId,r);
                }
                int last=history.seq;
                boolean more;
                do{
                    Map<String,Object> req=map("op","history","afterSeq",history.seq);
                    synchronized(Engine.this){
                        check();if(advertise){req.put("ext",EXT);req.put("retain",store.opted());}
                    }
                    w.write(req);Map<String,Object> page=w.read();more=history.add(page);
                    if(advertise&&!media&&EXT.equals(page.get("ext"))&&Picture.CAP.equals(page.get("media"))){
                        w.write(map("op","photo-cap","media",Picture.CAP));Map<String,Object> answer=w.read();
                        require(Boolean.TRUE.equals(answer.get("ok"))&&Picture.CAP.equals(answer.get("media")));
                        media=true;
                    }
                    synchronized(Engine.this){
                        check();
                        if(EXT.equals(page.get("ext"))){
                            // The phone only knows our protocol after it has seen the first extended history request.
                            if(!advertise){advertise=true;more=true;}
                            else{
                                peer12=true;
                                if(Boolean.TRUE.equals(page.get("retain")))store.peerConsent();
                                remote=obj(page.get("daily"));photoPeer=media;
                            }
                        }
                    }
                }while(more);
                List<Map<String,Object>> fresh=null;
                if(last==0||history.seq!=last)fresh=media?decorate(history,w,cache):history.copy();
                synchronized(Engine.this){
                    check();if(!closing&&fresh!=null)rows=fresh;
                    if(queued==null&&signal.isEmpty())Engine.this.wait(650);
                }
            }
        }
    }
    public void run(){
        try{
            for(;;){
                Lane lane;
                synchronized(this){
                    while(!live()){
                        if(closed)return;
                        if(renewEnd!=0&&now()>=renewEnd){renewEnd=0;end();note="本次续期超时，原配对保留";continue;}
                        if(offer!=null){offer=null;end();note="配对已超时，请重新开始";}
                        wait(1000);
                    }
                    lane=new Lane();
                }
                String failure=pc?"等手机打开文字端，请检查双方 Tailscale":"等待电脑，请检查 Tailscale 和电脑窗口";
                try{lane.connect();}
                catch(BindException e){failure="无法绑定指定地址，请核对 Tailscale 或端口占用";}
                catch(Exception e){if(e instanceof NetworkIssue)failure=e.getMessage();}
                synchronized(this){
                    if(generation!=lane.gen)continue;
                    if(!sas.isEmpty()){offer=null;failure="配对未完成，请重新核对两屏数字";}
                    else if(online)failure="连接中断，恢复后先核对原号";
                    else if(lane.socket!=null)failure="未通过双端核对，请检查配对、地址和时间";
                    end();note=failure;
                    if(!closed)wait(pc?lane.socket==null?3600:400:1800);
                }
            }
        }catch(InterruptedException e){shutdown();Thread.currentThread().interrupt();}
    }
    static final class NetworkIssue extends IOException {
        NetworkIssue(String message){super(message);}
    }
private boolean photoPeer;
    private String photoOut;
    synchronized boolean photos(){return false;}
    synchronized void submitPhoto(String data,long revision)throws Exception{
        require(pc&&photos()&&store.pending().isEmpty()&&queued==null);
        submit(Picture.note(data),revision,null,"");photoOut=data;
    }
    synchronized String sendPhonePhoto(String room,String data)throws Exception{
        require(!pc&&photos()&&store.current().id.equals(room));
        String id=UUID.randomUUID().toString();
        store.putPicture(id,"phone",data);notifyAll();return id;
    }
    static List<Map<String,Object>> decorate(History history,DmWire w,Map<String,String> cache)throws Exception{
        List<Map<String,Object>> decorated=new ArrayList<>();Set<String> live=new HashSet<>();
        for(Map<String,Object> row:history.copy()){
            if(Picture.item(row)){
                String id=str(row,"clientMessageId");live.add(id);
                String data=cache.get(id);
                if(data==null){
                    w.write(map("op","photo-read","clientMessageId",id));
                    Map<String,Object> response=w.read();
                    data="";
                    if(Boolean.TRUE.equals(response.get("ok"))&&id.equals(response.get("clientMessageId"))){
                        String payload=str(response,"data");
                        if(Picture.note(payload).equals(row.get("text")))data=payload;
                    }
                    cache.put(id,data);
                }
                if(!data.isEmpty()){
                    row=new LinkedHashMap<>(row);row.put("picture",data);
                }
            }
            decorated.add(row);
        }
        cache.keySet().retainAll(live);return decorated;
    }
}
