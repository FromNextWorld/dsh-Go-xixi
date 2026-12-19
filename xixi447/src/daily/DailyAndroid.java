package io.xixi.go447.local;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.security.keystore.*;
import android.system.*;
import io.xixi.go447.PairScope;
import java.io.*;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.UUID;
import javax.crypto.*;
import static io.xixi.go447.local.BowlJson.require;

/** In-process mobile boundary. The launcher supplies an opaque one-use reference, never text. */
public final class DailyAndroid {
    static final String REF="daily-review-ref";
    private static final String AES="xixi.go447.aes.v1", EC="xixi.go447.phone.v1";
    private static DailyInbox box;
    private static Context app;
    private static Review invitation;
    private DailyAndroid(){}
    private static void sync(File dir)throws Exception{
        FileDescriptor fd=Os.open(dir.getAbsolutePath(),OsConstants.O_RDONLY,0);
        try{Os.fsync(fd);}finally{Os.close(fd);}
    }
    private static KeyStore keys()throws Exception{
        KeyStore db=KeyStore.getInstance("AndroidKeyStore");db.load(null);return db;
    }
    public static synchronized DailyInbox open(Context context){
        if(box!=null)return box;
        try{
            app=context.getApplicationContext();AppRuntime.init(app);
            File directory=new File(app.getNoBackupFilesDir(),"xixi-daily-v1");
            KeyStore ks=keys();
            if(!ks.containsAlias(AES)){
                require(!directory.exists()&&!new File(directory.getParentFile(),directory.getName()+"-memory09").exists()&&
                    !new File(directory.getParentFile(),directory.getName()+"-memory211").exists()&&
                    !new File(directory.getParentFile(),"xixi-memory-v1").exists());
                KeyGenerator gen=KeyGenerator.getInstance("AES","AndroidKeyStore");
                gen.init(new KeyGenParameterSpec.Builder(AES,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
                gen.generateKey();
            }
            Key key=ks.getKey(AES,null);require(key instanceof SecretKey&&key.getEncoded()==null);
            DailyInbox ready=new DailyInbox(new DailyJournal(directory,(SecretKey)key,DailyAndroid::sync),
                PairScope::watermark,PairScope::untilMs,()->problem().isEmpty()||Account.permitted(),System::currentTimeMillis,SystemClock::elapsedRealtime);
            ready.attachMemory(new MemoryVault(new File(app.getNoBackupFilesDir(),"xixi-memory-v1"),
                (SecretKey)key,DailyAndroid::memoryKeys,DailyAndroid::sync,
                (sid,action)->PairScope.idle(sid,action::run),PairScope::date,MemoryPins.EXPECT));
            box=ready;
            return box;
        }catch(Exception unavailable){throw new IllegalStateException("日常答复存储暂不可用");}
    }
    private static KeyPair memoryKeys(String sid,boolean create)throws Exception{
        require(DailyInbox.uuid(sid));
        String alias="xixi.go447.import."+DailyInbox.hash(sid);
        KeyStore ks=keys();
        if(!ks.containsAlias(alias)){
            require(create);
            KeyPairGenerator g=KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore");
            g.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA1)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP).build());
            g.generateKeyPair();
        }
        Key k=ks.getKey(alias,null);
        require(k instanceof PrivateKey&&k.getEncoded()==null);
        return new KeyPair(ks.getCertificate(alias).getPublicKey(),(PrivateKey)k);
    }
    private static KeyPair phone()throws Exception{
        KeyStore ks=keys();
        if(!ks.containsAlias(EC)){
            KeyPairGenerator gen=KeyPairGenerator.getInstance("EC","AndroidKeyStore");
            gen.initialize(new KeyGenParameterSpec.Builder(EC,KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).build());
            gen.generateKeyPair();
        }
        Key k=ks.getKey(EC,null);require(k instanceof PrivateKey&&k.getEncoded()==null);
        return new KeyPair(ks.getCertificate(EC).getPublicKey(),(PrivateKey)k);
    }
    static String problem(){
        return Account.current()==null?"DeepSeek 尚未登录，可独立核准 Go 文字。":"";
    }
    static final class Review{
        final String sid,nonce=UUID.randomUUID().toString();
        final long after,cap,created=SystemClock.elapsedRealtime(),limit;
        Review(String s,long mark,long max){
            sid=s;after=mark;cap=max;limit=Math.min(Math.min(max,Account.limit()),System.currentTimeMillis()+DailyInbox.MAX);
        }
        boolean validPair(){
            return SystemClock.elapsedRealtime()-created<180000&&cap>System.currentTimeMillis()&&
                PairScope.watermark(sid)==after&&PairScope.untilMs(sid)==cap;
        }
        DailyLink startArgon(String key,boolean basis,boolean off,boolean content)throws Exception{
            require(validPair()&&basis&&off&&content);KeyPair k=phone();require(validPair());
            return box.beginArgon(sid,after,cap,k,key,basis,off,content);
        }
        boolean current(){
            return SystemClock.elapsedRealtime()-created<180000&&limit>System.currentTimeMillis()&&
                PairScope.watermark(sid)==after&&PairScope.untilMs(sid)==cap;
        }
        DailyLink start(String choice)throws Exception{
            require(Target211.matches(choice)&&current()&&problem().isEmpty());KeyPair key=phone();require(current());
            return box.begin(sid,after,limit,key,DailyInbox.TREE,0,choice);
        }
    }
    public static void review(Activity activity,String sessionId,long afterSeq){
        try{
            require(Looper.myLooper()==Looper.getMainLooper()&&!activity.isFinishing()&&!activity.isDestroyed()&&
                activity.hasWindowFocus()&&!activity.getSystemService(KeyguardManager.class).isDeviceLocked());
            require(DailyInbox.uuid(sessionId)&&afterSeq>=0&&PairScope.watermark(sessionId)==afterSeq);
            Review r=new Review(sessionId,afterSeq,PairScope.untilMs(sessionId));require(r.validPair());
            synchronized(DailyAndroid.class){invitation=r;}
            activity.startActivity(new Intent(activity,DailyActivity.class).putExtra(REF,r.nonce));
        }catch(Exception denied){
            synchronized(DailyAndroid.class){invitation=null;}
            throw new IllegalStateException("请在当前长期配对的手机会话中重新核对");
        }
    }
    static synchronized Review take(String ref){
        Review r=invitation;
        if(r==null||!r.nonce.equals(ref))return null;
        invitation=null;
        return r.validPair()?r:null;
    }
}
