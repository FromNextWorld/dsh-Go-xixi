package io.xixi.go447.local;
import java.util.UUID;
import java.util.function.*;
import static io.xixi.go447.local.BowlJson.require;

/** One user-approved, foreground-only question. The ephemeral child owns no durable storage. */
final class ScreenSession implements AutoCloseable,Runnable {
    private final LongSupplier elapsed;
    private final BooleanSupplier validDevice;
    private final String session=UUID.randomUUID().toString(),grant=UUID.randomUUID().toString(),memory;
    private final Account.Epoch epoch;
    private final int port;
    private final boolean simulated;
    private final long deadline,wait;
    final long until;
    private volatile boolean closed;
    private volatile PrivatePipe pipe;
    private volatile ScreenGate gate;
    ScreenSession(String memo,BooleanSupplier guard,LongSupplier clock,int external,boolean simulation,long timeout)throws Exception{
        epoch=Account.current();require(epoch!=null&&guard.getAsBoolean()&&(external==ScreenGate.PORT||external==0&&simulation));
        ScreenProtocol.textLimit(memo);
        memory=memo;validDevice=guard;elapsed=clock;port=external;simulated=simulation;wait=timeout;
        long now=System.currentTimeMillis();
        until=Math.min(epoch.until,now+600000);deadline=clock.getAsLong()+until-now;
    }
    void start(){ScreenGate.async(this);}
    boolean valid(){
        try{return !closed&&epoch.live()&&System.currentTimeMillis()<until&&elapsed.getAsLong()<deadline&&validDevice.getAsBoolean();}
        catch(Exception bad){return false;}
    }
    String token(){ScreenGate g=gate;return g==null?"":g.display();}
    boolean spent(){ScreenGate g=gate;return g!=null&&g.spent();}
    int outerPort(){ScreenGate g=gate;return g==null?0:g.port();}
    public void run(){
        try{
            require(valid());
            try(PrivatePipe host=new PrivatePipe(epoch,session,grant,until,this::valid)){
                pipe=host;host.open(Target211.SESSION);
                ScreenGo go=new ScreenGo(host,session,grant,memory,simulated);
                require(go.prepare(Target211.SESSION,this::valid)&&valid());
                try(ScreenGate local=new ScreenGate(port,go,until,deadline,elapsed,wait)){
                    gate=local;
                    while(valid()&&local.open())Thread.sleep(60);
                }
            }
        }catch(Exception denied){/* no recovery or extra send */}
        finally{close();}
    }
    public void close(){
        closed=true;
        ScreenGate g=gate;if(g!=null)g.close();
        PrivatePipe p=pipe;if(p!=null)p.close();
    }
}
