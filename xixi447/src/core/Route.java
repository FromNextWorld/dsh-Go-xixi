package io.xixi.go447;
import java.io.*;
import java.net.*;
import java.util.*;
import static io.xixi.go447.BowlJson.*;

/** 326 DmTailPass IPv4 rules. The locator is public, never an authorization factor. */
final class Route {
    static final int PORT=47364;
    final String pc,phone,node;
    Route(String pc,String phone,String node)throws Exception{
        this.pc=address(pc); this.phone=address(phone);this.node=node;
        require(!pc.equals(phone)&&node!=null&&node.length()<=100);
    }
    static String address(String ip)throws Exception{
        String[] t=ip.split("\\.",-1);
        require(t.length==4&&"100".equals(t[0])&&!"100.100.100.100".equals(ip));
        for(int i=1;i<4;i++){
            int n=Integer.parseInt(t[i]);
            require(n>=0&&n<256&&Integer.toString(n).equals(t[i])&&(i!=1||n>=64&&n<128));
        }
        return ip;
    }
    String scope(){return "xixi-direct362/1|"+pc+"|"+phone+"|"+PORT;}
    // Seven digits encode the 22-bit offset, one Luhn check digit catches typos.
    String locator(){
        String[] s=pc.split("\\.");
        int offset=(Integer.parseInt(s[1])-64)*65536+Integer.parseInt(s[2])*256+Integer.parseInt(s[3]);
        String code=String.format(Locale.ROOT,"%07d",offset);int sum=0;
        for(int i=0;i<7;i++){int v=(code.charAt(i)-'0')*(i%2==0?2:1);sum+=v/10+v%10;}
        return code+((10-sum%10)%10);
    }
    static Route decode(String code,String phone)throws Exception{
        require(code.matches("[0-9]{8}"));int v=Integer.parseInt(code.substring(0,7));
        Route r=new Route("100."+(64+(v>>16))+"."+((v>>8)&255)+"."+(v&255),phone,"");
        require(code.equals(r.locator()));return r;
    }
    static String digits(String v){return v.substring(0,4)+"  "+v.substring(4);}
    static void endpoints(Socket s,String local,String peer,int port,boolean server)throws Exception{
        require(s.isConnected()&&!s.isClosed()&&s.getLocalAddress().getHostAddress().equals(local)
            &&s.getInetAddress().getHostAddress().equals(peer)&&(server?s.getLocalPort():s.getPort())==port);
    }
    static Socket accept(ServerSocket listener,String local,String peer,int port)throws Exception{
        Socket s=listener.accept();
        try{ endpoints(s,local,peer,port,true);return s; }
        catch(Exception e){s.close();throw e;}
    }
    interface Transport {
        Socket open(Route r,Guard guard)throws Exception;
        boolean valid(Route r,Socket s)throws Exception;
    }
    interface Guard {
        void track(Closeable s)throws Exception;
        void check()throws Exception;
    }
}
