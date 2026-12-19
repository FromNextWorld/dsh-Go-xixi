package io.xixi.go447.local;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;
import static io.xixi.go447.local.BowlJson.require;
import static io.xixi.go447.local.ScreenProtocol.*;

/** Minimal single-use HTTP server. No HTTP proxy, disk-backed parsing, logging, cache or retries. */
final class ScreenGate implements AutoCloseable {
    static final int PORT=47440;
    static final long PROCESS_MS=45000;
    interface Backend extends AutoCloseable{
        boolean live();
        boolean simulated();
        String ask(Frame f,BooleanSupplier active)throws Exception;
        void close();
    }
    private final Backend backend;
    private final ServerSocket listener;
    private final Set<Socket> clients=new HashSet<>();
    private final byte[] token=random(16);
    private final LongSupplier elapsed;
    private final long untilWall,untilTick,processing;
    private volatile boolean closed,claimed;
    static void async(Runnable job){
        Thread t=new Thread(job,"screen440");t.setDaemon(true);t.start();
    }
    ScreenGate(int port,Backend go,long wall,long tick,LongSupplier clock,long timeout)throws Exception{
        long left=wall-System.currentTimeMillis();
        require((port==PORT||port==0)&&left>0&&left<=600000&&timeout>0&&timeout<=PROCESS_MS&&go.live());
        backend=go;untilWall=wall;untilTick=tick;elapsed=clock;processing=timeout;
        listener=new ServerSocket(port,3,InetAddress.getByName("127.0.0.1"));
        listener.setSoTimeout(200);
        async(this::listen);
    }
    int port(){return listener.getLocalPort();}
    boolean open(){return !closed&&System.currentTimeMillis()<untilWall&&elapsed.getAsLong()<untilTick&&backend.live();}
    synchronized String display(){return open()&&!claimed?DailyPair.hex(token):"";}
    boolean spent(){return claimed;}
    private void listen(){
        try{
            while(open()){
                try{
                    Socket socket=listener.accept();
                    synchronized(this){
                        if(!open()||clients.size()>=3||!socket.getInetAddress().isLoopbackAddress()){socket.close();continue;}
                        clients.add(socket);
                    }
                    async(()->handle(socket));
                }catch(SocketTimeoutException idle){}
            }
        }catch(Exception stop){/* never emit socket contents */}
        finally{close();}
    }
    @Override public void close(){
        synchronized(this){
            if(closed)return;
            closed=true;clear(token);
            try{listener.close();}catch(IOException ignored){}
            for(Socket socket:clients)try{socket.close();}catch(IOException ignored){}
        }
        backend.close();
    }
    private void deadline(Socket s,long end)throws Exception{
        long left=end-elapsed.getAsLong();
        if(left<=0)throw new SocketTimeoutException();
        s.setSoTimeout((int)Math.min(5000,left));
    }
    private byte[] body(Socket s,InputStream in)throws Exception{
        long end=elapsed.getAsLong()+5000;
        StringBuilder header=new StringBuilder();
        int tail=0;
        for(int i=0;i<4096;i++){
            if(in.available()==0)deadline(s,end);
            int b=in.read();require(b==10||b==13||(b>=32&&b<=126));
            header.append((char)b);tail=(tail<<8)|b;
            if(tail==0x0d0a0d0a)break;
        }
        require(tail==0x0d0a0d0a);
        String[] lines=header.toString().split("\r\n");
        require(lines.length>=4&&lines.length<=32&&"POST /v1/screen HTTP/1.1".equals(lines[0]));
        Map<String,String> fields=new HashMap<>();
        for(int i=1;i<lines.length;i++){
            String line=lines[i];int n=line.indexOf(':');require(n>0);
            String name=line.substring(0,n).toLowerCase(Locale.ROOT),v=line.substring(n+1).trim();
            require(name.matches("[a-z0-9-]+")&&!v.isEmpty()&&v.indexOf('\r')<0&&v.indexOf('\n')<0&&fields.put(name,v)==null);
            require(!Arrays.asList("transfer-encoding","content-encoding","expect","origin","upgrade","trailer","proxy-authorization").contains(name));
        }
        require(("127.0.0.1:"+port()).equals(fields.get("host"))&&"application/json".equalsIgnoreCase(fields.get("content-type")));
        String length=fields.get("content-length");require(length!=null&&length.matches("[1-9][0-9]{0,9}"));
        long value=Long.parseLong(length);if(value>BODY)throw new Fault(413,"BODY_TOO_LARGE");
        byte[] body=new byte[(int)value];boolean ok=false;
        try{
            for(int n=0;n<body.length;){
                deadline(s,end);int step=in.read(body,n,body.length-n);require(step>0);n+=step;
            }
            require(elapsed.getAsLong()<end&&in.available()==0);
            ok=true;return body;
        }finally{if(!ok)clear(body);}
    }
    private void reply(Socket s,int status,byte[] data,long limit,long wall)throws Exception{
        try{
            byte[] hdr=("HTTP/1.1 "+status+(status==200?" OK":" Error")+"\r\nContent-Type: application/json\r\nCache-Control: no-store\r\nConnection: close\r\nContent-Length: "+data.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII);
            OutputStream out=s.getOutputStream();
            // This is the final commit. close() races only before or after this short bounded write.
            synchronized(this){
                if(!open()||elapsed.getAsLong()>=limit||System.currentTimeMillis()>=wall)return;
                out.write(hdr);out.write(data);out.flush();
            }
        }finally{clear(data);}
    }
    private void handle(Socket s){
        boolean mine=false;
        Opened request=null;byte[] key=null;
        try{
            BufferedInputStream in=new BufferedInputStream(s.getInputStream(),4096);
            try{
                byte[] b=body(s,in);
                long received=System.currentTimeMillis(),tick=elapsed.getAsLong();
                synchronized(this){
                    if(!open()){clear(b);return;}
                    key=token.clone();
                }
                request=ScreenProtocol.open(key,b);
                synchronized(this){
                    if(!open())return;
                    if(claimed)throw new Fault(409,"SPENT");
                    mine=claimed=true;
                }
                Frame f=parseQuestion(request.bytes,received);
                try{process(s,in,key,request.nonce,f,tick+processing,received+processing);}
                finally{f.release();}
            }catch(Exception problem){
                Fault error=problem instanceof Fault?(Fault)problem:problem instanceof SocketTimeoutException?
                    new Fault(408,"READ_TIMEOUT"):new Fault(400,"BAD_REQUEST");
                byte[] out=error(error);
                if(request!=null)out=seal(key,request.nonce,error.status,out);
                reply(s,error.status,out,untilTick,untilWall);
            }
        }catch(Exception ignored){/* no partial result or error echo */}
        finally{
            clear(key);if(request!=null)clear(request.bytes);
            synchronized(this){clients.remove(s);}
            try{s.close();}catch(IOException ignored){}
            if(mine)close();
        }
    }
    private void process(Socket s,BufferedInputStream in,byte[] key,String nonce,Frame frame,long deadline,long wall)throws Exception{
        // A client that has already half-closed cannot wait for an answer. Spend the grant, send nothing.
        s.setSoTimeout(10);
        try{in.read();return;}catch(SocketTimeoutException stillHere){}
        AtomicBoolean cancelled=new AtomicBoolean();
        BooleanSupplier active=()->!cancelled.get()&&open()&&!s.isClosed()&&elapsed.getAsLong()<deadline&&System.currentTimeMillis()<wall;
        FutureTask<String> job=new FutureTask<>(()->backend.ask(frame,active));
        s.setSoTimeout(45);async(job);
        try{
            for(;;){
                if(!open())return;
                if(elapsed.getAsLong()>=deadline||System.currentTimeMillis()>=wall)throw new Fault(504,"TIMEOUT");
                // Half-close, USB loss or any pipelined byte cancels the sole outstanding question.
                try{in.read();return;}catch(SocketTimeoutException waiting){}
                if(!open())return;
                if(elapsed.getAsLong()>=deadline||System.currentTimeMillis()>=wall)throw new Fault(504,"TIMEOUT");
                if(!job.isDone())continue;
                try{
                    byte[] payload=success(frame,job.get(),backend.simulated());
                    if(!active.getAsBoolean()){clear(payload);throw new Fault(504,"TIMEOUT");}
                    byte[] wire=seal(key,nonce,200,payload);
                    if(!active.getAsBoolean()){clear(wire);throw new Fault(504,"TIMEOUT");}
                    reply(s,200,wire,deadline,wall);return;
                }catch(Fault fault){throw fault;}
                catch(java.util.concurrent.ExecutionException bad){
                    if(bad.getCause() instanceof Fault)throw (Fault)bad.getCause();
                    throw new Fault(502,"GO_FAILED");
                }catch(Exception bad){throw new Fault(502,"GO_FAILED");}
            }
        }finally{cancelled.set(true);job.cancel(true);}
    }
}
