package io.xixi.go447.local;
import android.content.Context;
import android.system.Os;
import java.io.*;
import java.net.InetAddress;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static io.xixi.go447.local.BowlJson.require;

/** Adapted from dsh-Go v2.1.1 DirectLaunch.kt. Only signed package libraries can execute.
 * Only code and the public endpoint's DNS records enter the private runtime directory. */
final class AppRuntime {
    static void init(Context app){Account.init(()->launch(app,false));Account.initArgon(()->launch(app,true));}
    private static String lib(File nativeDir,String id)throws Exception{
        File f=new File(nativeDir,"lib447"+id+".so");
        require(f.isFile()&&f.canRead()&&f.getCanonicalFile().getParentFile().equals(nativeDir));
        return f.getAbsolutePath();
    }
    private static void install(Context app,File dir,String name,String expected)throws Exception{
        File dest=new File(dir,name);require(!Files.isSymbolicLink(dest.toPath()));
        if(dest.isFile()&&dest.length()<16777216&&expected.equals(MemoryPack.sha(Files.readAllBytes(dest.toPath()))))return;
        byte[] buf=new byte[65536];
        File tmp=File.createTempFile("new",".tmp",dir);
        try{
            try(InputStream in=app.getAssets().open("private/"+name);FileOutputStream out=new FileOutputStream(tmp)){
                int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);out.getFD().sync();
            }
            require(expected.equals(MemoryPack.sha(Files.readAllBytes(tmp.toPath())))&&tmp.setReadOnly());
            Files.move(tmp.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{tmp.delete();}
    }
    private static Process launch(Context app,boolean argon)throws Exception{
        require("io.xixi.go447".equals(app.getPackageName()));
        File libs=new File(app.getApplicationInfo().nativeLibraryDir).getCanonicalFile();
        File dir=new File(app.getNoBackupFilesDir(),argon?"private-argon":"private-host");
        require(!Files.isSymbolicLink(dir.toPath())&&(dir.isDirectory()||dir.mkdir()));
        String[] files={"ld-linux-aarch64.so.1","libc.so.6","libdl.so.2","libgcc_s.so.1","libm.so.6","libpthread.so.0","libstdc++.so.6"};
        String[] ids={"ld","c","dl","gcc","m","pthread","cpp"};
        for(int i=0;i<files.length;i++){
            File alias=new File(dir,files[i]);
            if(Files.isSymbolicLink(alias.toPath()))Files.delete(alias.toPath());
            Os.symlink(lib(libs,ids[i]),alias.getPath());
        }
        String entry=argon?"argon.cjs":"host.cjs",domain=argon?"opencode.ai":"api.deepseek.com";
        install(app,dir,entry,argon?RuntimeLock.ARGON:ScreenPin.TREE);
        install(app,dir,"dns.mjs",ScreenPin.DNS);
        install(app,dir,"boot.mjs",ScreenPin.BOOT);
        // Let Android resolve the only model host through the user's active resolver.
        StringBuilder hosts=new StringBuilder();
        for(InetAddress ip:InetAddress.getAllByName(domain)){
            if(!ip.isLoopbackAddress()&&!ip.isAnyLocalAddress()&&!ip.isLinkLocalAddress()&&!ip.isMulticastAddress())
                hosts.append(ip.getHostAddress()).append(" ").append(domain).append("\n");
        }
        require(hosts.length()>0);
        Files.write(new File(dir,"hosts").toPath(),hosts.toString().getBytes(StandardCharsets.US_ASCII));
        Files.write(new File(dir,"resolv.conf").toPath(),"nameserver 127.0.0.1\n".getBytes(StandardCharsets.US_ASCII));
        ProcessBuilder pb=new ProcessBuilder(lib(libs,"ld"),"--library-path",dir.getCanonicalPath(),lib(libs,"node"),
            "--no-addons","--no-warnings","--dns-result-order=ipv4first","--import="+new File(dir,"boot.mjs"),new File(dir,entry).toString());
        pb.directory(dir);pb.environment().clear();pb.environment().put("LANG","C.UTF-8");
        return pb.start();
    }
}
