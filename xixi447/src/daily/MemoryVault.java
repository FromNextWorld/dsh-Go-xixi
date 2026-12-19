package io.xixi.go447.local;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import static io.xixi.go447.local.BowlJson.*;

/** SAF receives a sealed envelope; no plaintext index or transfer key on disk. */
final class MemoryVault {
    interface Keys{KeyPair get(String sid,boolean create)throws Exception;}
    interface Action{void run()throws Exception;}
    interface Gate{void idle(String sid,Action action)throws Exception;}
    interface Source{long date(String room,String id,long seq,String inputHash)throws Exception;}
    static final class State {
        final String room,envelope;
        final boolean enabled;
        final MemoryPack pack;
        State(String sid,String file,boolean on,MemoryPack data){room=sid;envelope=file;enabled=on;pack=data;}
    }
    private final File base;
    private final SecretKey key;
    private final Keys keys;
    private final DmStore.Sync sync;
    private final String expected;
    private final Gate gate;
    final Source source;
    private State cached;
    MemoryVault(File dir,SecretKey local,Keys keyReader,DmStore.Sync fs,Gate check,Source dates,String pin){
        base=dir;key=local;keys=keyReader;sync=fs;gate=check;source=dates;expected=pin;
    }
    private File file(String sid,String suffix)throws Exception{
        require(DailyInbox.uuid(sid)&&!Files.isSymbolicLink(base.toPath()));
        File f=new File(base,sid+suffix);require(!Files.isSymbolicLink(f.toPath()));return f;
    }
    private void put(File f,byte[] data)throws Exception{
        require(base.isDirectory()||base.mkdirs());
        File tmp=new File(base,f.getName()+".new");
        require(!Files.isSymbolicLink(tmp.toPath()));
        try(FileOutputStream out=new FileOutputStream(tmp)){out.write(data);out.getFD().sync();}
        Files.move(tmp.toPath(),f.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);sync.flush(base);
    }
    private Cipher aead(String sid,byte[] iv)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        if(iv==null)c.init(Cipher.ENCRYPT_MODE,key);
        else c.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv,0,12));
        c.updateAAD(DailyInbox.utf("xixi/phone-memory/1/"+sid));return c;
    }
    private void commit(State s)throws Exception{
        cached=null;
        Cipher c=aead(s.room,null);require(c.getIV().length==12);
        byte[] flag=bytes(map("v",1,"sessionId",s.room,"enabled",s.enabled,"file",s.envelope,"pin",expected));
        ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(c.getIV());b.write(c.doFinal(flag));
        put(file(s.room,".policy"),b.toByteArray());cached=s;
    }
    private State state(String room,boolean reread,boolean include)throws Exception{
        File policy=file(room,".policy");
        if(!policy.exists()){require(!file(room,".xmem").exists());return new State(room,"",false,null);}
        require(policy.isFile()&&policy.length()>28&&policy.length()<1024);
        byte[] bytes=Files.readAllBytes(policy.toPath());
        Map<String,Object> record=parse(aead(room,bytes).doFinal(bytes,12,bytes.length-12));
        require(record.size()==5&&num(record,"v")==1&&room.equals(str(record,"sessionId"))&&expected.equals(str(record,"pin"))
            &&record.get("enabled") instanceof Boolean);
        String fileId=str(record,"file");boolean on=Boolean.TRUE.equals(record.get("enabled"));
        require(fileId.matches("[0-9a-f]{64}"));
        MemoryPack book=null;
        if(include){
            File f=file(room,".xmem");require(f.isFile()&&f.length()<=MemoryPack.LIMIT);
            byte[] payload=Files.readAllBytes(f.toPath());require(fileId.equals(MemoryPack.sha(payload)));
            if(!reread&&cached!=null&&cached.room.equals(room)&&cached.envelope.equals(fileId))book=cached.pack;
            if(book==null)book=MemoryPack.open(payload,keys.get(room,false),expected);
        }
        State s=new State(room,fileId,on,book);
        if(include)cached=on?s:null;
        return s;
    }
    State active(String room)throws Exception{return state(room,false,true);}
    State verify(String room)throws Exception{cached=null;return state(room,true,true);}
    byte[] publicKey(String room)throws Exception{
        gate.idle(room,()->{});
        byte[] der=MemoryPack.publicDer(keys.get(room,!file(room,".xmem").exists()));
        gate.idle(room,()->{});return der;
    }
    void install(String room,byte[] envelope)throws Exception{
        gate.idle(room,()->{});
        boolean verified=false;
        try{verified=verify(room).pack!=null;}catch(Exception damaged){/* a repair must satisfy the same pin and private key */}
        require(!verified);
        MemoryPack.open(envelope,keys.get(room,false),expected);
        String hash=MemoryPack.sha(envelope);
        gate.idle(room,()->{
            commit(new State(room,hash,false,null)); // an interrupted import cannot turn memory on
            put(file(room,".xmem"),envelope);
        });
    }
    void toggle(String room,boolean on)throws Exception{
        gate.idle(room,()->{});
        State s=state(room,true,on);
        require(!on||s.pack!=null);
        gate.idle(room,()->commit(new State(room,s.envelope,on,on?s.pack:null)));
    }
    void forget(){cached=null;}
}
