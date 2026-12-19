package io.xixi.go447;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;

/** 326 DmStore encrypted, atomic per-message files. Only the phone keeps history.
 * 1.2 keeps one unconfirmed outgoing text encrypted until receipt; no PC history. */
final class DmStore {
    interface Sync {void flush(File dir)throws Exception;}
    private final File root;
    private final SecretKey device;
    private final boolean pc;
    private final Sync sync;
    private byte[] journalKey;
    private final String name;
    private boolean broken;
    private Grant grant;
    private boolean paused;
    private String pending="",hash="",pendingText="",pendingGrant="";
    private boolean opted,background;
    private String blockedGrant="";
    private boolean permanent;
    private Map<String,Object> waiting=map();
    private final Map<String,Map<String,Object>> finals=new HashMap<>();
    private final List<Map<String,Object>> rows=new ArrayList<>();
    private final Map<String,Map<String,Object>> index=new HashMap<>();
    DmStore(File dir,SecretKey key,boolean pc,Sync durable)throws Exception{
        this.pc=pc;root=dir;device=key;sync=durable;name=pc?"pc.v1":"phone.v1";
        require(root.isDirectory()||root.mkdirs());
        if(!file(name).exists())return;
        Map<String,Object> state=read(name,device);
        Route r=new Route(str(state,"pc"),str(state,"phone"),str(state,"node"));
        grant=new Grant(r,str(state,"id"),num(state,"start"),raw(str(state,"key")));
        require(state.get("paused") instanceof Boolean);paused=(Boolean)state.get("paused");
        pending=str(state,"pending");hash=str(state,"hash");
        require((pending.isEmpty()&&hash.isEmpty())||(pc&&uuid(pending)&&raw(hash).length==32));
        if(state.containsKey("dailyV2")){
            Map<String,Object> extra=obj(state.get("dailyV2"));
            require(grant.id.equals(str(extra,"room")));
            opted=Boolean.TRUE.equals(extra.get("keep"));
            grant.lasting=opted&&Boolean.TRUE.equals(extra.get("paired"));
            background=!pc&&grant.lasting&&Boolean.TRUE.equals(extra.get("background"));
            blockedGrant=str(extra,"disabled");permanent=Boolean.TRUE.equals(extra.get("revoked"));
            require(blockedGrant.isEmpty()||uuid(blockedGrant));
            pendingText=str(extra,"body");pendingGrant=str(extra,"scope");
            require((pendingText.isEmpty()&&pendingGrant.isEmpty())||
                pc&&!pending.isEmpty()&&digest(pendingText).equals(hash)&&(pendingGrant.isEmpty()||uuid(pendingGrant)));
            waiting=obj(extra.get("waiting"));require(!pc||waiting.isEmpty());
        }
        if(!pc){
            journalKey=raw(str(state,"local"));require(journalKey.length==32);
            File[] files=root.listFiles();require(files!=null);
            int count=0;
            for(File f:files)if(f.getName().startsWith(grant.id+".")&&f.getName().endsWith(".dm"))count++;
            for(int i=1;i<=count;i++){
                Map<String,Object> m=read(rowFile(i),new SecretKeySpec(journalKey,"AES"));
                checkRow(m,i);remember(m);
            }
        }
    }
    private File file(String n){return new File(root,n);}
    private String rowFile(int seq){return grant.id+"."+seq+".dm";}
    private byte[] aad(String n){return utf(DOMAIN+"/"+name+"/"+n);}
    static void atomic(File f,byte[] bytes)throws Exception{
        File tmp=new File(f.getParentFile(),f.getName()+".new");
        try(FileOutputStream out=new FileOutputStream(tmp)){out.write(bytes);out.getFD().sync();}
        Files.move(tmp.toPath(),f.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
    }
    private void write(String n,Map<String,Object> data,SecretKey key)throws Exception{
        require(!broken);broken=true;
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE,key);require(c.getIV().length==12);
        c.updateAAD(aad(n));
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        b.write(c.getIV());b.write(c.doFinal(bytes(data)));
        atomic(file(n),b.toByteArray());sync.flush(root);broken=false;
    }
    private Map<String,Object> read(String n,SecretKey key)throws Exception{
        File f=file(n);require(f.length()>28&&f.length()<256000);
        byte[] box=Files.readAllBytes(f.toPath());
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,box,0,12));c.updateAAD(aad(n));
        return parse(c.doFinal(box,12,box.length-12));
    }

    // Device-sealed index + per-job records in a separate namespace. No credentials from Direct leave the device.
    synchronized Map<String,Object> creative(String slot,Map<String,Object> value)throws Exception{
        require(!pc&&enabled()&&lasting()&&(uuid(slot)||"index".equals(slot)));
        String fileName="creative447-"+grant.id+"-"+slot+".sealed";
        if(value!=null){
            require(bytes(value).length<200000);
            write(fileName,value,device);
            return value;
        }
        return file(fileName).isFile()?read(fileName,device):map();
    }
    synchronized boolean creativeIdle(){
        return !pc&&enabled()&&lasting()&&waiting.isEmpty();
    }
    synchronized boolean creativeVacant(String id){
        return creativeIdle()&&uuid(id)&&!index.containsKey(id);
    }
    synchronized void creativeAppend(String id,String preview)throws Exception{
        require(!pc&&enabled()&&lasting()&&uuid(id)&&waiting.isEmpty());
        putPicture(id,"phone",preview);
    }

    private void save()throws Exception{
        require(grant!=null);
        Map<String,Object> state=map("pc",grant.route.pc,"phone",grant.route.phone,"node",grant.route.node,
            "id",grant.id,"start",grant.start,"key",b64(grant.key),"paused",paused,"pending",pending,"hash",hash);
        state.put("dailyV2",map("room",grant.id,"keep",opted,"paired",grant.lasting,"background",background,
            "disabled",blockedGrant,"revoked",permanent,"body",pendingText,"scope",pendingGrant,"waiting",waiting));
        if(!pc)state.put("local",b64(journalKey));
        write(name,state,device);
    }
    synchronized void bind(Grant g)throws Exception{
        require(grant==null&&!file(name).exists()&&g.valid(System.currentTimeMillis()));
        grant=g;paused=false;opted=true;if(!pc){journalKey=new byte[32];new SecureRandom().nextBytes(journalKey);}
        save();
    }
    synchronized boolean opted(){return opted;}
    synchronized boolean lasting(){return grant!=null&&grant.lasting;}
    synchronized boolean background(){return background&&lasting()&&enabled();}
    synchronized void background(boolean on)throws Exception{
        require(!pc&&(!on||enabled()&&lasting()));if(background!=on){background=on;save();}
    }
    synchronized void renew(String id)throws Exception{
        require(!paused&&!broken&&grant!=null&&grant.id.equals(id)&&System.currentTimeMillis()>=grant.start-300000);
        opted=true;grant.lasting=true;save();
    }
    synchronized void peerConsent()throws Exception{
        require(enabled());
        if(opted&&!grant.lasting){grant.lasting=true;save();}
    }
    synchronized String disabled(){return blockedGrant;}
    synchronized void block(String id,boolean revoke)throws Exception{
        require(!pc&&grant!=null);
        if(uuid(id)){
            permanent=revoke||blockedGrant.equals(id)&&permanent;
            blockedGrant=id;
        }
        waiting=map();save();
    }
    synchronized void resumeGrant(String id,long mark)throws Exception{
        require(!pc&&lasting()&&enabled()&&!permanent&&uuid(id)&&id.equals(blockedGrant)&&mark==size());
        blockedGrant="";save();
    }
    synchronized Map<String,Object> turn(){return new LinkedHashMap<>(waiting);}
    synchronized void intend(Map<String,Object> turn)throws Exception{
        require(!pc&&enabled()&&lasting()&&waiting.isEmpty()&&grant.id.equals(str(turn,"sessionId")));
        require(uuid(str(turn,"id"))&&uuid(str(turn,"grantId"))&&!blockedGrant.equals(turn.get("grantId")));
        waiting=new LinkedHashMap<>(turn);save();
    }
    synchronized void finishTurn(String id)throws Exception{
        require(!pc&&grant!=null&&id.equals(waiting.get("id")));waiting=map();save();
    }
    synchronized Map<String,Object> result(String id){return finals.get(id);}
    synchronized Grant current(){return grant;}
    synchronized boolean enabled(){return !broken&&!paused&&grant!=null&&grant.valid(System.currentTimeMillis());}
    synchronized boolean broken(){return broken;}
    synchronized boolean paused(){return paused;}
    synchronized void pause(boolean value)throws Exception{
        require(grant!=null&&!broken);paused=value;if(value)waiting=map();save();
    }
    synchronized void revoke()throws Exception{
        // Keep the local history key in a device-sealed, read-only archive. Never keep channel credentials.
        if(!pc&&grant!=null&&journalKey!=null&&!broken&&size()>0){
            write("history-"+grant.id+".sealed",map("room",grant.id,"local",b64(journalKey),"size",size(),"at",System.currentTimeMillis()),device);
        }
        broken=true;
        Files.deleteIfExists(file(name+".new").toPath());
        Files.deleteIfExists(file(name).toPath());sync.flush(root);
        if(grant!=null){
            Arrays.fill(grant.key,(byte)0);
            if(journalKey!=null)Arrays.fill(journalKey,(byte)0);
            // The revoked session's .dm files are never attached to a new pairing.
        }
        pending=hash=pendingText=pendingGrant=blockedGrant="";grant=null;paused=opted=background=permanent=false;
        rows.clear();index.clear();finals.clear();waiting=map();broken=false;
    }
    synchronized List<Map<String,Object>> past()throws Exception{
        require(!pc);File[] list=root.listFiles();require(list!=null);
        List<Map<String,Object>> headers=new ArrayList<>();
        for(File f:list){
            String n=f.getName();
            if(!n.startsWith("history-")||!n.endsWith(".sealed"))continue;
            Map<String,Object> m=read(n,device);String id=str(m,"room");
            require(uuid(id)&&n.equals("history-"+id+".sealed"));
            headers.add(map("room",id,"size",num(m,"size"),"at",num(m,"at")));
        }
        return headers;
    }
    synchronized List<Map<String,Object>> archive(String room,int before)throws Exception{
        require(!pc&&uuid(room));
        Map<String,Object> saved=read("history-"+room+".sealed",device);
        require(str(saved,"room").equals(room));
        byte[] k=raw(str(saved,"local"));List<Map<String,Object>> copy=new ArrayList<>();
        int last=(int)Math.min(num(saved,"size"),before);
        try{
            for(int i=Math.max(1,last-39);i<=last;i++){
                Map<String,Object> row=read(room+"."+i+".dm",new SecretKeySpec(k,"AES"));
                checkRow(row,i);copy.add(row);
            }
        }finally{Arrays.fill(k,(byte)0);}
        return copy;
    }
    // Local evidence of the one manual choice. Survives revoking the transport.
    // Unlike the direct journal it contains only the selected session and full input id.
    synchronized Map<String,Object> choice()throws Exception{
        require(!pc&&!broken);
        if(!file("choice.v1").exists())return map("sessionId","","id","");
        Map<String,Object> r=read("choice.v1",device);
        require(r.size()==2&&uuid(str(r,"id"))&&("solo".equals(str(r,"sessionId"))||uuid(str(r,"sessionId"))));
        return r;
    }
    synchronized void choose(String session,String id)throws Exception{
        require(!pc&&!broken&&!file("choice.v1").exists()&&uuid(id));
        require("solo".equals(session)||enabled()&&grant.id.equals(session));
        write("choice.v1",map("sessionId",session,"id",id),device);
    }
    synchronized String pending(){return pending;}
    synchronized String pendingHash(){return hash;}
    synchronized String pendingText(){return pendingText;}
    synchronized String pendingGrant(){return pendingGrant;}
    synchronized void stage(String id,String body,String scope)throws Exception{
        require(scope.isEmpty()||uuid(scope));
        require(enabled()&&pc&&uuid(id));String h=digest(body);
        require(pending.isEmpty()||(id.equals(pending)&&h.equals(hash)));
        require(pending.isEmpty()||scope.equals(pendingGrant));
        pending=id;hash=h;pendingText=body;pendingGrant=scope;save();
    }
    synchronized void clear(String id)throws Exception{
        require(enabled()&&pc&&!pending.isEmpty()&&pending.equals(id));pending=hash=pendingText=pendingGrant="";save();
    }
    static void text(String t)throws Exception{
        require(t!=null&&t.length()<=2000&&!t.trim().isEmpty()&&t.indexOf('\0')<0);
        for(int i=0;i<t.length();i++){
            char c=t.charAt(i);
            if(Character.isHighSurrogate(c))require(++i<t.length()&&Character.isLowSurrogate(t.charAt(i)));
            else require(!Character.isLowSurrogate(c));
        }
    }
    static void checkRow(Map<String,Object> m,long seq)throws Exception{
        require(m.size()==8&&num(m,"seq")==seq&&num(m,"at")>0&&uuid(str(m,"clientMessageId")));
        String reply=str(m,"replyTo"),kind=str(m,"kind"),source=str(m,"source");
        String body=str(m,"text");
        if("final".equals(kind))require(!body.trim().isEmpty()&&body.indexOf('\0')<0&&utf(body).length<=32768);
        else text(body);
        boolean manual="manual".equals(kind);require(manual||"final".equals(kind));
        require(manual?"manual".equals(source):source.matches("[a-zA-Z0-9._/-]{1,80}"));
        require(reply.isEmpty()?manual:uuid(reply));
        require("phone".equals(str(m,"from"))||("pc".equals(str(m,"from"))&&manual&&reply.isEmpty()));
    }
    private void remember(Map<String,Object> m)throws Exception{
        if("final".equals(m.get("kind"))){
            String ref=str(m,"replyTo");require(index.containsKey(ref)&&"pc".equals(find(ref).get("from"))&&finals.put(ref,m)==null);
        }
        require(index.put(str(m,"clientMessageId"),m)==null);rows.add(m);
    }
    synchronized int size(){return rows.size();}
    synchronized Map<String,Object> find(String id){return index.get(id);}
    synchronized List<Map<String,Object>> page(int after,int limit)throws Exception{
        require(after>=0&&after<=size()&&limit>0);
        return new ArrayList<>(rows.subList(after,Math.min(rows.size(),after+limit)));
    }
    synchronized Map<String,Object> append(String id,String from,String body,String reply,String kind,String source)throws Exception{
        require(!pc&&enabled());
        Map<String,Object> old=find(id);
        if(old!=null){
            require(from.equals(old.get("from"))&&body.equals(old.get("text"))&&reply.equals(old.get("replyTo"))
                &&kind.equals(old.get("kind"))&&source.equals(old.get("source")));
            return old;
        }
        if(!reply.isEmpty())require(index.containsKey(reply)&&"pc".equals(find(reply).get("from")));
        if("final".equals(kind))require(!finals.containsKey(reply));
        int seq=size()+1;
        Map<String,Object> m=Collections.unmodifiableMap(map("seq",seq,"clientMessageId",id,"from",from,
            "text",body,"at",System.currentTimeMillis(),"replyTo",reply,"kind",kind,"source",source));
        checkRow(m,seq);require(!file(rowFile(seq)).exists());
        write(rowFile(seq),m,new SecretKeySpec(journalKey,"AES"));remember(m);return m;
    }
// Authenticate the file, pair, row and bytes independently. The 1.1/1.2 journal format is unchanged.
    private String imageFile(String id)throws Exception{
        require(!pc&&enabled()&&uuid(id));
        return grant.id+"."+id+".jpg.sealed";
    }
    synchronized Map<String,Object> putPicture(String id,String author,String data)throws Exception{
        String body=Picture.note(data);
        String file=imageFile(id);
        Map<String,Object> old=find(id);
        if(old!=null){
            require(Picture.item(old)&&body.equals(old.get("text"))&&author.equals(old.get("from"))&&data.equals(picture(id)));
            return old;
        }
        require(!this.file(file).exists());
        write(file,map("room",grant.id,"id",id,"jpeg",data),new SecretKeySpec(journalKey,"AES"));
        return append(id,author,body,"","manual","manual");
    }
    synchronized String picture(String id)throws Exception{
        String f=imageFile(id);
        Map<String,Object> row=find(id);
        if(!Picture.item(row)||!file(f).isFile())return "";
        Map<String,Object> m=read(f,new SecretKeySpec(journalKey,"AES"));
        require(grant.id.equals(m.get("room"))&&id.equals(m.get("id"))&&m.size()==3);
        String data=str(m,"jpeg");require(Picture.note(data).equals(row.get("text")));
        return data;
    }
}
