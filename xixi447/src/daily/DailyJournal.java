package io.xixi.go447.local;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import static io.xixi.go447.local.BowlJson.*;

/** Private daily store. A single encrypted replacement commits both answer and evidence.
 * The single-question journal and the manual chat database are never opened here. */
final class DailyJournal {
    // Read legacy 0.8 and 0.9 stores without claiming their grants or mutating pending rows.
    static final int OLD=8,MEM=9,NEW=211;
    final File base,legacy,memory09;
    private File root(int era)throws IOException {
        require(era==OLD||era==MEM||era==NEW);
        return era==NEW?base:era==MEM?memory09:legacy;
    }
    private final SecretKey key;
    private final DmStore.Sync sync;
    DailyJournal(File root,SecretKey key,DmStore.Sync sync)throws Exception {
        legacy=root;
        memory09=new File(root.getParentFile(),root.getName()+"-memory09");
        base=new File(root.getParentFile(),root.getName()+"-memory211");
        require(!Files.isSymbolicLink(root.toPath())&&!Files.isSymbolicLink(memory09.toPath())&&!Files.isSymbolicLink(base.toPath()));
        require(base.isDirectory()||base.mkdirs());
        this.key=key;this.sync=sync;
    }
    private File dir(File root,String sid)throws Exception {
        require(DailyInbox.uuid(sid));
        File d=new File(root,sid);
        require(!Files.isSymbolicLink(d.toPath()));
        return d;
    }
    private Cipher codec(int op,String sid,String name,byte[] iv,int era)throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        if(iv==null)c.init(op,key);
        else c.init(op,key,new GCMParameterSpec(128,iv,0,12));
        c.updateAAD(((era==OLD?"daily-363/1|":era==MEM?"memory-362/1|":"memory-211/1|")+sid+"|"+name).getBytes(StandardCharsets.US_ASCII));
        return c;
    }
    void write(String sid,String name,Map<String,Object> value)throws Exception {
        File d=dir(base,sid);require(name.equals("grant")||(!new File(dir(legacy,sid),name).exists()&&!new File(dir(memory09,sid),name).exists()));
        require(name.equals("grant")||DailyInbox.uuid(name));
        if(!d.exists()){require(d.mkdir());sync.flush(base);}
        require(d.isDirectory());
        File f=new File(d,name),tmp=new File(d,name+".new");
        require(!Files.isSymbolicLink(tmp.toPath())&&!Files.isSymbolicLink(f.toPath()));
        Cipher c=codec(Cipher.ENCRYPT_MODE,sid,name,null,NEW);
        byte[] data=bytes(value);
        require(c.getIV().length==12 && data.length<120000);
        try(FileOutputStream stream=new FileOutputStream(tmp)){
            stream.write(c.getIV());stream.write(c.doFinal(data));stream.getFD().sync();
        }finally{Arrays.fill(data,(byte)0);}
        Files.move(tmp.toPath(),f.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        sync.flush(d);
    }
    Map<String,Object> read(String sid,String name)throws Exception {
        return read(sid,name,NEW);
    }
    Map<String,Object> read(String sid,String name,int era)throws Exception {
        require("grant".equals(name)||DailyInbox.uuid(name));
        File f=new File(dir(root(era),sid),name);
        require(!Files.isSymbolicLink(f.toPath())&&f.isFile()&&f.length()>28&&f.length()<120028);
        byte[] data=Files.readAllBytes(f.toPath());
        Cipher c=codec(Cipher.DECRYPT_MODE,sid,name,data,era);
        byte[] plain=c.doFinal(data,12,data.length-12);
        try{return parse(plain);}finally{Arrays.fill(plain,(byte)0);}
    }
    List<String> names(String sid,int era)throws Exception {
        File d=dir(root(era),sid);
        if(!d.exists())return Collections.emptyList();
        String[] names=d.list();require(names!=null);
        List<String> out=new ArrayList<>();
        for(String name:names){
            if(name.endsWith(".new")){
                String base=name.substring(0,name.length()-4);
                require("grant".equals(base)||DailyInbox.uuid(base));
                continue; // no dispatch until the spent marker has been committed
            }
            require("grant".equals(name)||DailyInbox.uuid(name));out.add(name);
        }
        require(out.isEmpty()||out.contains("grant"));
        return out;
    }
}
