package io.xixi.go447.local;
import java.io.*;
import java.util.*;
import java.security.Permission;
import java.util.concurrent.atomic.*;
/** JDK 17 offline adapter. Only the private process launcher and the UI/clock are replaced. */
@SuppressWarnings("removal")
public final class ScreenLab extends SecurityManager {
    private static final AtomicInteger violations=new AtomicInteger();
    private static String exe;
    static void deny(){violations.incrementAndGet();throw new SecurityException("isolated");}
    public void checkPermission(Permission p){
        if(p instanceof FilePermission){
            String a=p.getActions();
            if(a.contains("write")||a.contains("delete")||a.contains("execute")&&!exe.equals(p.getName()))deny();
        }
        if(p instanceof RuntimePermission&&"setSecurityManager".equals(p.getName()))deny();
    }
    public void checkConnect(String host,int port){if(!"127.0.0.1".equals(host))deny();}
    public void checkAccept(String host,int port){if(!"127.0.0.1".equals(host))deny();}
    public void checkListen(int port){if(port!=47440&&port!=0)deny();}
    public static void main(String[] argv)throws Exception{
        long wait=Long.parseLong(argv[0]);
        String[] command=Arrays.copyOfRange(argv,1,argv.length);
        exe=command[0];
        final AtomicBoolean grant=new AtomicBoolean(true);
        final AtomicLong jump=new AtomicLong();
        Account.init(()->new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start());
        Account.login(DailyPair.hex(ScreenProtocol.random(32)),300000);
        System.setSecurityManager(new ScreenLab());
        BufferedReader commands=new BufferedReader(new InputStreamReader(System.in));
        ScreenSession s=new ScreenSession("仅合成测试",grant::get,()->System.nanoTime()/1000000+jump.get(),47440,true,wait);
        Thread worker=new Thread(s);worker.start();
        for(int i=0;i<500&&s.token().isEmpty()&&worker.isAlive();i++)Thread.sleep(20);
        if(!s.token().isEmpty())System.out.println("READY "+s.token());
        else System.out.println("NOTREADY "+violations.get());
        for(String cmd;(cmd=commands.readLine())!=null;){
            if(cmd.equals("stop"))break;
            if(cmd.equals("revoke")){grant.set(false);s.close();}
            if(cmd.equals("expire"))jump.set(600000);
            if(cmd.equals("rotate"))Account.login(DailyPair.hex(ScreenProtocol.random(32)),300000);
            if(cmd.equals("spent"))System.out.println(s.spent()?"SPENT":"FREE");
        }
        s.close();worker.join(2500);Account.clear();
        System.out.println("DONE "+violations.get()+" "+worker.isAlive());
    }
}
