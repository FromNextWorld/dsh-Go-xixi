package io.xixi.go447.local;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.MGF1ParameterSpec;
import java.time.LocalDate;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static io.xixi.go447.local.BowlJson.*;

final class MemoryPack {
    static final int MAX=16*1024*1024, HEADER=8+32+256+12, LIMIT=MAX+HEADER+16;
    static final byte[] MAGIC="XG447A\r\n".getBytes(StandardCharsets.US_ASCII);
    final String persona;
    final List<Entry> entries;
    static final class Entry {
        final String id,kind,date,body;
        Entry(String i,String k,String d,String t){id=i;kind=k;date=d;body=t;}
    }
    MemoryPack(String p,List<Entry> list){persona=p;entries=Collections.unmodifiableList(list);}
    static String sha(byte[] data)throws Exception{return DailyPair.hex(MessageDigest.getInstance("SHA-256").digest(data));}
    static MemoryPack validate(byte[] plain,String pin)throws Exception{
        require(plain.length>0&&plain.length<=MAX&&pin.matches("[0-9a-f]{64}")&&sha(plain).equals(pin));
        Map<String,Object> m=parse(plain);
        require(m.size()==3&&num(m,"v")==1&&m.get("entries") instanceof List);
        String persona=str(m,"persona");require(DailyInbox.text(persona,4096));
        List<?> rows=(List<?>)m.get("entries");require(!rows.isEmpty()&&rows.size()<=20000);
        Set<String> ids=new HashSet<>();
        ArrayList<Entry> entries=new ArrayList<>(rows.size());
        for(Object item:rows){
            Map<String,Object> e=obj(item);
            String id=str(e,"id"),kind=str(e,"kind"),date=str(e,"date"),body=str(e,"text");
            require(e.size()==4&&id.matches("[a-z0-9_-]{1,64}")&&ids.add(id));
            require(kind.equals("fact")||kind.equals("diary")||kind.equals("chat")||kind.equals("note"));
            require(date.isEmpty()||date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")&&LocalDate.parse(date).getYear()>0);
            require(DailyInbox.text(body,2048));entries.add(new Entry(id,kind,date,body));
        }
        return new MemoryPack(persona,entries);
    }
    static byte[] publicDer(KeyPair kp)throws Exception{
        RSAPublicKey k=(RSAPublicKey)kp.getPublic();
        require(k.getModulus().bitLength()==2048&&k.getPublicExponent().equals(java.math.BigInteger.valueOf(65537)));
        return k.getEncoded();
    }
    static MemoryPack open(byte[] sealed,KeyPair kp,String pin)throws Exception{
        require(sealed.length>HEADER+16&&sealed.length<=LIMIT);
        require(Arrays.equals(MAGIC,Arrays.copyOfRange(sealed,0,8)));
        require(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(publicDer(kp)),Arrays.copyOfRange(sealed,8,40)));
        Cipher unwrap=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        unwrap.init(Cipher.DECRYPT_MODE,kp.getPrivate(),new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA1,PSource.PSpecified.DEFAULT));
        byte[] k=unwrap.doFinal(sealed,40,256),plain=null;
        try{
            require(k.length==32);
            Cipher a=Cipher.getInstance("AES/GCM/NoPadding");
            a.init(Cipher.DECRYPT_MODE,new SecretKeySpec(k,"AES"),new GCMParameterSpec(128,sealed,HEADER-12,12));
            a.updateAAD(sealed,0,HEADER);plain=a.doFinal(sealed,HEADER,sealed.length-HEADER);
            return validate(plain,pin);
        }finally{
            Arrays.fill(k,(byte)0);if(plain!=null)Arrays.fill(plain,(byte)0);
        }
    }
    static byte[] read(InputStream in)throws Exception{
        require(in!=null);
        ByteArrayOutputStream b=new ByteArrayOutputStream(16384);byte[] chunk=new byte[32768];
        for(int n;(n=in.read(chunk))!=-1;){
            require(n>0&&b.size()+n<=LIMIT);b.write(chunk,0,n);
        }
        return b.toByteArray();
    }
}
