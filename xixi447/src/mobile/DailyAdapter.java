package io.xixi.go447;
import io.xixi.go447.local.DailyInbox;
import java.util.Map;

/** Direct call into the same process; no callbacks can submit a result map. */
final class DailyAdapter implements DailyDrive.Box {
    private final DailyInbox box;
    DailyAdapter(DailyInbox local){box=local;}
    public Map<String,Object> status(String room)throws Exception{return box.status(room);}
    public Map<String,Object> receive(String room,long seq,String id,String text)throws Exception{return box.receive(room,seq,id,text);}
    public Map<String,Object> lookup(String room,String id)throws Exception{return box.lookup(room,id);}
    public void stop(String room,boolean revoke)throws Exception{if(revoke)box.revoke(room);else box.pause(room);}
}
