package io.xixi.go447.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.HttpsURLConnection;
import static io.xixi.go447.local.BowlJson.*;

/** Adaptation of the pinned @deepseek-ai/dsh-deepseek-account web PKCE flow.
 * The callback socket has a different path, lifetime and ephemeral port from Screen440. */
final class PlatformLogin implements AutoCloseable {
    private static final String PLATFORM="https://platform.deepseek.com";
    private static final String LOOP="127.0.0.1";
    interface Browser {void open(String url)throws Exception;}
    private volatile ServerSocket listener;
    private volatile boolean cancelled;
    private long until=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
    private static String b64(byte[] b){return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    private void valid()throws Exception{require(!cancelled&&System.nanoTime()<until);}
    static String trusted(String url,String path)throws Exception{
        URI uri=new URI(url);
        require("https".equals(uri.getScheme())&&"platform.deepseek.com".equals(uri.getRawAuthority())
            &&path.equals(uri.getRawPath())&&uri.getFragment()==null);
        return uri.toASCIIString();
    }
    private static Map<String,Object> post(String method,Map<String,Object> body)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL(PLATFORM+"/auth-api/v0/dsh/"+method).openConnection(Proxy.NO_PROXY);
        c.setUseCaches(false);c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Content-Type","application/json");c.setRequestProperty("Cache-Control","no-store");
        c.setRequestProperty("x-client-platform","web");c.setRequestProperty("x-client-version","2.1.1");
        c.setRequestProperty("x-client-bundle-id","");c.setRequestProperty("x-client-locale","zh_CN");
        c.setRequestProperty("x-client-timezone-offset",String.valueOf(TimeZone.getDefault().getOffset(System.currentTimeMillis())/1000));
        byte[] payload=bytes(body);c.setFixedLengthStreamingMode(payload.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(payload);}
            require(c.getResponseCode()==200);
            try(InputStream in=c.getInputStream();ByteArrayOutputStream b=new ByteArrayOutputStream()){
                byte[] buf=new byte[2048];int n;
                while((n=in.read(buf))!=-1){require(b.size()+n<=65536);b.write(buf,0,n);}
                Map<String,Object> reply=parse(b.toByteArray());require(num(reply,"code")==0);
                Map<String,Object> data=obj(reply.get("data"));require(num(data,"biz_code")==0);
                return obj(data.get("biz_data"));
            }
        }finally{ScreenProtocol.clear(payload);c.disconnect();}
    }
    static String parseCallback(String header,String state,int port)throws Exception{
        String[] lines=header.split("\r\n"),first=lines[0].split(" ",-1);
        require(first.length==3&&"GET".equals(first[0])&&"HTTP/1.1".equals(first[2]));
        int hosts=0;
        for(int i=1;i<lines.length;i++){
            int n=lines[i].indexOf(':');require(n>0);
            if("Host".equalsIgnoreCase(lines[i].substring(0,n))){
                require((LOOP+":"+port).equals(lines[i].substring(n+1).trim()));hosts++;
            }
        }
        require(hosts==1);
        URI uri=new URI(first[1]);
        require(uri.getScheme()==null&&uri.getAuthority()==null&&uri.getFragment()==null&&"/oauth/callback".equals(uri.getRawPath()));
        Map<String,String> fields=new HashMap<>();require(uri.getRawQuery()!=null);
        for(String part:uri.getRawQuery().split("&",-1)){
            int at=part.indexOf('=');require(at>0);
            String k=URLDecoder.decode(part.substring(0,at),"UTF-8"),v=URLDecoder.decode(part.substring(at+1),"UTF-8");
            require(fields.put(k,v)==null);
        }
        require(fields.containsKey("state")&&MessageDigest.isEqual(DailyInbox.utf(state),DailyInbox.utf(fields.get("state"))));
        String code=fields.get("code");require(code!=null&&code.matches("[!-~]{1,2048}"));return code;
    }
    private String callback(ServerSocket sock,String state)throws Exception{
        sock.setSoTimeout(500);
        while(true){
            valid();
            try(Socket peer=sock.accept()){
                require(peer.getInetAddress().isLoopbackAddress());peer.setSoTimeout(1800);
                BufferedInputStream in=new BufferedInputStream(peer.getInputStream());
                StringBuilder buf=new StringBuilder();int tail=0;
                while(buf.length()<12288&&tail!=0x0d0a0d0a){
                    valid();int b=in.read();if(b<0)break;buf.append((char)b);tail=(tail<<8)|b;
                }
                if(tail!=0x0d0a0d0a)continue;
                String code;
                try{code=parseCallback(buf.toString(),state,sock.getLocalPort());}
                catch(Exception rejected){continue;}
                OutputStream out=peer.getOutputStream();
                out.write(DailyInbox.utf("HTTP/1.1 200 OK\r\nCache-Control: no-store\r\nConnection: close\r\nReferrer-Policy: no-referrer\r\nContent-Security-Policy: default-src 'none'\r\nContent-Type: text/plain; charset=utf-8\r\n\r\n请回到希希随行确认登录。"));
                out.flush();return code;
            }catch(SocketTimeoutException ignored){}
        }
    }
    String request(Browser browser)throws Exception{
        String verifier=b64(ScreenProtocol.random(32)),state=b64(ScreenProtocol.random(32));
        try(ServerSocket sock=new ServerSocket(0,3,InetAddress.getByName(LOOP))){
            listener=sock;valid();require(sock.getLocalPort()!=ScreenGate.PORT);
            String redirect="http://"+LOOP+":"+sock.getLocalPort()+"/oauth/callback";
            Map<String,Object> init=post("auth_init",map("code_challenge",b64(DailyPair.sha(DailyInbox.utf(verifier))),
                "code_challenge_method","S256","state",state,"redirect_uri",redirect,"locale","zh_CN","login_source","web"));
            long seconds=num(init,"expires_in");require(seconds>0&&!str(init,"authorize_id").isEmpty());
            until=Math.min(until,System.nanoTime()+TimeUnit.SECONDS.toNanos(Math.min(seconds,180)));
            valid();browser.open(trusted(str(init,"authorize_url"),"/dsh/authorize"));
            String code=callback(sock,state);valid();
            Map<String,Object> result=post("auth_exchange",map("code",code,"code_verifier",verifier,"redirect_uri",redirect,
                "device_id",UUID.randomUUID().toString(),"device_model","android-arm64","os_version",System.getProperty("os.version","Android")));
            valid();trusted(str(result,"authorized_url"),"/dsh/authorized");
            return str(result,"token");
        }
    }
    public void close(){cancelled=true;try{if(listener!=null)listener.close();}catch(IOException ignored){}}
}
