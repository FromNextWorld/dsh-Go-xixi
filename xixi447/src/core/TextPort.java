package io.xixi.go447;
import java.util.*;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;

/** In-process phone API. No Intent, service, host, model call or network-accessible approval. */
public final class TextPort {
    public interface SavedFinal {
        /** Trusted local lookup only. Must never start work. */
        Map<String,Object> lookup(String clientMessageId)throws Exception;
    }
    private final DmStore store;
    private final String session;
    private final SavedFinal saved;
    TextPort(DmStore store,SavedFinal verifiedLocalResults)throws Exception{
        this.store=store;saved=verifiedLocalResults;
        synchronized(store){require(store.enabled());session=store.current().id;}
    }
    private void permitted()throws Exception{require(store.enabled()&&session.equals(store.current().id));}
    public List<Map<String,Object>> inbox(int afterSeq)throws Exception{
        synchronized(store){
            permitted();List<Map<String,Object>> result=new ArrayList<>();
            for(Map<String,Object> row:store.page(afterSeq,Math.max(1,store.size()))){
                if(!"pc".equals(row.get("from")))continue;
                result.add(map("sessionId",session,"seq",num(row,"seq"),"clientMessageId",str(row,"clientMessageId"),"text",str(row,"text")));
            }
            return result;
        }
    }
    public String sendManual(String text)throws Exception{return reply("",text,"manual","manual");}
    public String replyManual(String clientMessageId,String text)throws Exception{
        require(uuid(clientMessageId));return reply(clientMessageId,text,"manual","manual");
    }
    public String replyFinal(String clientMessageId,String text,String source)throws Exception{
        synchronized(store){
            permitted();require(saved!=null&&uuid(clientMessageId)&&store.find(clientMessageId)!=null);
            require("pc".equals(store.find(clientMessageId).get("from")));
        }
        Map<String,Object> r=saved.lookup(clientMessageId);
        require(r!=null&&clientMessageId.equals(str(r,"requestId"))&&"completed".equals(str(r,"state"))
            &&"stop".equals(str(r,"finish"))&&num(r,"saves")==1&&num(r,"calls")==1
            &&text.equals(str(r,"text"))&&source.equals(str(r,"source"))&&!"manual".equals(source));
        return reply(clientMessageId,text,"final",source);
    }
    private String reply(String id,String text,String kind,String source)throws Exception{
        synchronized(store){
            permitted();
            if(!id.isEmpty())for(Map<String,Object> row:store.page(0,Math.max(1,store.size()))){
                if(id.equals(row.get("replyTo"))&&kind.equals(row.get("kind"))){
                    require(text.equals(row.get("text"))&&source.equals(row.get("source")));return str(row,"clientMessageId");
                }
            }
            String own=UUID.randomUUID().toString();
            store.append(own,"phone",text,id,kind,source);return own;
        }
    }
}
