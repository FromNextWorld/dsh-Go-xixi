package io.xixi.go447;

import android.content.Context;
import android.net.*;
import java.net.*;
import java.util.*;
import static io.xixi.go447.BowlJson.require;

/** e5800 per-socket VPN binding. Resolve only literal approved IPv4 addresses. */
final class DmTailNet implements Route.Transport {
    private final ConnectivityManager mgr;
    private Network bound;
    private long checked;
    DmTailNet(Context ctx){mgr=ctx.getSystemService(ConnectivityManager.class);}
    private static final class Choice { Network network;String ip; }
    @SuppressWarnings("deprecation")
    private Choice find(String expected)throws Exception{
        Set<Network> candidates=new LinkedHashSet<>();
        candidates.add(mgr.getActiveNetwork());Collections.addAll(candidates,mgr.getAllNetworks());
        Choice choice=null;
        for(Network n:candidates){
            if(n==null)continue;
            NetworkCapabilities cap=mgr.getNetworkCapabilities(n);
            if(cap==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN))continue;
            LinkProperties link=mgr.getLinkProperties(n);if(link==null)continue;
            for(LinkAddress a:link.getLinkAddresses()){
                String ip=a.getAddress().getHostAddress();
                try{Route.address(ip);}catch(Exception invalid){continue;}
                if(expected!=null&&!expected.equals(ip))continue;
                if(choice!=null)throw new Engine.NetworkIssue("有多个 VPN 地址，请只保留本机 Tailscale");
                choice=new Choice();choice.network=n;choice.ip=ip;
            }
        }
        if(choice==null)throw new Engine.NetworkIssue("请打开 Tailscale，并允许本应用使用该 VPN");
        return choice;
    }
    Route decode(String code)throws Exception{return Route.decode(code,find(null).ip);}
    public Socket open(Route r,Route.Guard guard)throws Exception{
        Choice c=find(r.phone);bound=c.network;
        Socket s=new Socket();guard.track(s);
        bound.bindSocket(s);s.bind(new InetSocketAddress(InetAddress.getByName(r.phone),0));
        guard.check();
        s.connect(new InetSocketAddress(InetAddress.getByName(r.pc),Route.PORT),4200);
        Route.endpoints(s,r.phone,r.pc,Route.PORT,false);
        require(bound.equals(find(r.phone).network));checked=android.os.SystemClock.elapsedRealtime();
        return s;
    }
    public boolean valid(Route r,Socket s)throws Exception{
        Route.endpoints(s,r.phone,r.pc,Route.PORT,false);
        long now=android.os.SystemClock.elapsedRealtime();
        if(now-checked>=800){require(bound.equals(find(r.phone).network));checked=now;}
        return true;
    }
}
