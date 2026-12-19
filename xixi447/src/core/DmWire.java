package io.xixi.go447;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.*;
import static io.xixi.go447.BowlJson.*;

/** e5800 DmWire/phone-wire: P-256 commitment, HKDF, directional AEAD.
 * Separate transcript, port scope, PSK and approval flow for the standalone app. */
final class DmWire implements AutoCloseable {
    static final long TERM=7L*24*3600000;
    static final String DOMAIN="xixi-direct362/text/v1";
    static final class Grant {
        final String id;
        final long start,until;
        volatile boolean lasting;
        final byte[] key;
        final Route route;
        Grant(Route r,String id,long start,byte[] key)throws Exception{
            require(uuid(id)&&key.length==32&&start>0);
            this.id=id;this.key=key;this.start=start;route=r;until=Math.addExact(start,TERM);
        }
        boolean valid(long now){return now>=start-300000&&(lasting||now<until);}
    }
    static boolean uuid(String s){return s!=null&&s.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}");}
    interface Gate {
        void verify()throws Exception;
        void confirm(String digits)throws Exception;
        void bind(Grant grant)throws Exception;
    }
    static byte[] utf(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static String b64(byte[] b){return Base64.getEncoder().encodeToString(b);}
    static byte[] raw(String s)throws IOException{
        byte[] b=Base64.getDecoder().decode(s);require(b64(b).equals(s));return b;
    }
    static byte[] sha(byte[] b)throws Exception{return MessageDigest.getInstance("SHA-256").digest(b);}
    static String digest(String t)throws Exception{return b64(sha(utf(t)));}
    static byte[] mac(byte[] key,byte[]... parts)throws Exception{
        Mac h=Mac.getInstance("HmacSHA256");h.init(new SecretKeySpec(key,"HmacSHA256"));
        for(byte[] p:parts)h.update(p);
        return h.doFinal();
    }
    static byte[] hkdf(byte[] shared,byte[] psk,byte[] t)throws Exception{
        byte[] prk=mac(sha(t),shared,psk),prev=new byte[0],m=new byte[96];
        for(int i=1;i<=3;i++){
            byte[] block=mac(prk,prev,utf(DOMAIN),new byte[]{(byte)i});
            Arrays.fill(prev,(byte)0);prev=block;
            System.arraycopy(prev,0,m,(i-1)*32,32);
        }
        Arrays.fill(prk,(byte)0);Arrays.fill(prev,(byte)0);return m;
    }
    private byte[] box(long n,boolean encrypt,byte[] data)throws Exception{
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(encrypt?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,
            new SecretKeySpec(m,encrypt==pc?0:32,32,"AES"),
            new GCMParameterSpec(128,ByteBuffer.allocate(12).putInt(0).putLong(n).array()));
        c.updateAAD(t);return c.doFinal(data);
    }
    private final DataInputStream in;
    private final DataOutputStream out;
    private final Gate gate;
    private final boolean pc;
    private final Socket socket;
    private long send,recv;
    private byte[] t,m;
    DmWire(Socket s,boolean pc,Gate g)throws Exception{
        socket=s;this.pc=pc;gate=g;
        in=new DataInputStream(s.getInputStream());out=new DataOutputStream(s.getOutputStream());
        s.setTcpNoDelay(true);s.setSoTimeout(10000);
    }
    Map<String,Object> read()throws Exception{
        int len=in.readInt();require(len>0&&len<=(m==null?4096:512000));
        byte[] frame=new byte[len];in.readFully(frame);
        gate.verify();
        Map<String,Object> q=parse(frame);
        if(m==null)return q;
        require(q.size()==2&&num(q,"n")==recv&&recv<Integer.MAX_VALUE);
        return parse(box(recv++,false,raw(str(q,"box"))));
    }
    void write(Map<String,Object> r)throws Exception{
        byte[] data=bytes(r);
        if(m!=null){
            require(send<Integer.MAX_VALUE);
            data=bytes(map("n",send,"box",b64(box(send,true,data))));send++;
        }
        require(data.length<=512000);gate.verify();
        out.writeInt(data.length);out.write(data);out.flush();
    }
    private void proof(String op,String sid)throws Exception{
        Map<String,Object> q=read();require(q.size()==2&&op.equals(str(q,"op"))&&sid.equals(str(q,"sessionId")));
    }
    void hello(Route route,Grant prior)throws Exception{
        hello(route,prior,false);
    }
    void hello(Route route,Grant prior,boolean renewal)throws Exception{
        boolean pair=prior==null;require(!pair||!renewal);
        String op=pair?"pair":renewal?"renew":"resume";
        KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair ephemeral=gen.generateKeyPair();
        byte[] mine=ephemeral.getPublic().getEncoded();String local=b64(mine);
        String c,s,id;long start;
        if(pc){
            id=pair?UUID.randomUUID().toString():prior.id;
            start=pair?System.currentTimeMillis():prior.start;c=local;
            write(map("v",DOMAIN,"op",op,"commit",digest(c),"id",id,"start",start));
            Map<String,Object> reply=read();require(reply.size()==1);s=str(reply,"key");
            write(map("key",c));
        }else{
            Map<String,Object> q=read();
            require(q.size()==5&&DOMAIN.equals(str(q,"v"))&&op.equals(str(q,"op")));
            id=str(q,"id");start=num(q,"start");require(uuid(id));
            if(pair)require(start>0&&Math.abs(start-System.currentTimeMillis())<=300000);
            else require(id.equals(prior.id)&&start==prior.start);
            s=local;write(map("key",s));
            Map<String,Object> reveal=read();require(reveal.size()==1);c=str(reveal,"key");
            require(MessageDigest.isEqual(sha(utf(c)),raw(str(q,"commit"))));
        }
        byte[] peer=raw(pc?s:c);
        require(peer.length==91&&mine.length==91&&!Arrays.equals(peer,mine)&&
            Arrays.equals(Arrays.copyOf(peer,27),Arrays.copyOf(mine,27)));
        KeyAgreement ec=KeyAgreement.getInstance("ECDH");ec.init(ephemeral.getPrivate());
        ec.doPhase(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(peer)),true);
        byte[] secret=ec.generateSecret();
        String scope=route.scope()+"|"+id+"|"+start;
        t=utf(DOMAIN+"|"+scope+"|"+op+"|"+c+"|"+s);
        byte[] pin=pair?new byte[0]:mac(prior.key,utf(scope));
        try{m=hkdf(secret,pin,t);}finally{Arrays.fill(secret,(byte)0);Arrays.fill(pin,(byte)0);}
        if(pair){
            byte[] sas=mac(m,utf("compare"),t);
            long code=(ByteBuffer.wrap(sas).getLong()&Long.MAX_VALUE)%100000000L;
            Arrays.fill(sas,(byte)0);socket.setSoTimeout(135000);
            gate.confirm(String.format(Locale.ROOT,"%08d",code));
        }
        // Each approval is encrypted. No chat or persistence before mutual key confirmation.
        if(pc){
            write(map("op","pc-ok","sessionId",id));proof("phone-ok",id);
        }else{
            proof("pc-ok",id);write(map("op","phone-ok","sessionId",id));
        }
        if(pair){
            Grant fresh=new Grant(route,id,start,Arrays.copyOfRange(m,64,96));
            if(pc){
                gate.bind(fresh);write(map("op","commit","sessionId",id));proof("stored",id);
            }else{
                proof("commit",id);gate.bind(fresh);write(map("op","stored","sessionId",id));
            }
        }
        Arrays.fill(m,64,96,(byte)0);
        socket.setSoTimeout(15000);gate.verify();
    }
    public void close(){if(m!=null)Arrays.fill(m,(byte)0);}
}
