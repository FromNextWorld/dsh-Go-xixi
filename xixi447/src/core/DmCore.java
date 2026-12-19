package io.xixi.go447;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static io.xixi.go447.BowlJson.*;
import static io.xixi.go447.DmWire.*;

/** e5800 DmCore.send + lookup + history and 359 pending receipt flow, text-only.
 * Each id belongs to one original, independent of final replies. */
final class DmCore {
    static final class Draft {
        private static final AtomicLong next=new AtomicLong();
        private long revision=next.incrementAndGet();
        void changed(){revision=next.incrementAndGet();}
        long version(){return revision;}
        boolean accepts(long accepted){return revision==accepted;}
    }
    static final class Out {
        final String id,body;
        final long revision;
        Out(String id,String body,long version)throws Exception{
            DmStore.text(body);require(uuid(id));this.id=id;this.body=body;revision=version;
        }
    }
    static Map<String,Object> answer(DmStore store,Map<String,Object> q)throws Exception{
        require(store.enabled());
        String op=str(q,"op");
        if(op.equals("history")){
            require(q.size()==2);long after=num(q,"afterSeq");require(after>=0&&after<=store.size());
            synchronized(store){
                List<Map<String,Object>> page=new ArrayList<>();
                int total=0;
                for(Map<String,Object> m:store.page((int)after,8)){
                    total+=bytes(m).length;if(total>300000)break;page.add(m);
                }
                return map("ok",true,"messages",page,"lastSeq",store.size(),"more",after+page.size()<store.size());
            }
        }
        String id=str(q,"clientMessageId");require(uuid(id));
        if(op.equals("lookup")){
            require(q.size()==2);
            Map<String,Object> m=store.find(id);
            return m==null?map("ok",false,"error","NOT_FOUND"):map("ok",true,"message",m);
        }
        require(op.equals("send")&&q.size()==3);
        String text=str(q,"text");
        synchronized(store){
            Map<String,Object> old=store.find(id);
            if(old!=null&&(!"pc".equals(old.get("from"))||!text.equals(old.get("text"))))
                return map("ok",false,"error","CONFLICT");
            return map("ok",true,"message",store.append(id,"pc",text,"","manual","manual"),"duplicate",old!=null);
        }
    }
    static void receipt(DmStore store,Map<String,Object> reply)throws Exception{
        require(Boolean.TRUE.equals(reply.get("ok")));
        Map<String,Object> row=obj(reply.get("message"));
        long n=num(row,"seq");require(n>0);DmStore.checkRow(row,n);
        require("pc".equals(str(row,"from"))&&store.pending().equals(str(row,"clientMessageId"))
                &&store.pendingHash().equals(digest(str(row,"text"))));
    }
    static final class History {
        int seq;
        private final List<Map<String,Object>> rows=new ArrayList<>();
        private final Set<String> seen=new HashSet<>(), pcIds=new HashSet<>(), replied=new HashSet<>();
        boolean add(Map<String,Object> r)throws Exception{
            require(Boolean.TRUE.equals(r.get("ok"))&&r.get("messages") instanceof List);
            List<?> page=(List<?>)r.get("messages");
            long last=num(r,"lastSeq");require(page.size()<=12&&last>=seq+page.size()&&last<=Integer.MAX_VALUE);
            boolean more=seq+page.size()<last;
            require((!more||!page.isEmpty())&&Boolean.valueOf(more).equals(r.get("more")));
            for(Object raw:page){
                Map<String,Object> row=obj(raw);DmStore.checkRow(row,seq+1);
                String reply=str(row,"replyTo");
                require(reply.isEmpty()||pcIds.contains(reply));
                if("final".equals(row.get("kind")))require(replied.add(reply));
                String id=str(row,"clientMessageId");
                require(seen.add(id));if("pc".equals(row.get("from")))pcIds.add(id);
                rows.add(row);seq++;if(rows.size()>80)rows.remove(0);
            }
            return more;
        }
        List<Map<String,Object>> copy(){return new ArrayList<>(rows);}
    }
}
