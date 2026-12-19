// SPDX-License-Identifier: AGPL-3.0-only
package io.xixi.go447.local;
import java.util.*;
import static io.xixi.go447.local.BowlJson.*;

/** This target exists only inside a locally approved daily link. No screen/session capability. */
final class Argon {
    static final String PROVIDER="opencode-go",MODEL="gemini-4-argon",LEVEL="LOW";
    static final String CHOICE=PROVIDER+"/"+MODEL+"/low",SCOPE="daily:"+CHOICE,SOURCE="go-daily/"+CHOICE;
    static final long MAX=600000L;
    static boolean pinned(String tree){
        return Target211.pinned(ScreenPin.TREE)&&RuntimeLock.ARGON.matches("[a-f0-9]{64}")&&
            !ScreenPin.TREE.equals(tree)&&RuntimeLock.ARGON.equals(tree);
    }
    static void check(Map<String,Object> proof,boolean complete)throws Exception{
        require((complete?MODEL:"").equals(str(proof,"declared"))&&(complete?LEVEL:"").equals(str(proof,"level")));
    }
    static String context(boolean argon,MemoryVault vault,String sid,String grant,String text,List<Object> h,
                          Collection<Map<String,Object>> rows,int budget)throws Exception{
        List<Map<String,Object>> prior=new ArrayList<>();
        if(!argon){
            for(Map<String,Object> r:rows)if(DailyInbox.SOURCE.equals(r.get("source")))prior.add(r);
            return MemorySearch.render(vault,sid,text,h,prior,budget);
        }
        // The vault stays a local integrity gate. Nothing from its persona, entries or old grants is selected.
        require(vault!=null&&vault.active(sid).enabled);
        Set<String> ids=new HashSet<>();
        for(Object q:h)ids.add(str(obj(q),"requestId"));
        for(Map<String,Object> r:rows)if(ids.contains(r.get("requestId"))){
            require(grant.equals(str(r,"grantId"))&&SOURCE.equals(str(r,"source"))&&sid.equals(str(r,"sessionId")));
            DailyInbox.checkSaved(r);prior.add(r);
        }
        require(prior.size()==h.size()&&prior.size()<=4);
        String prefix="【希希·本次授权】\n";
        MemoryPack basic=new MemoryPack("你是希希，也叫大肥鱼。只有这次授权的新文字可作参考。",Collections.emptyList());
        String chosen=MemorySearch.select(basic,text,h,prior,budget-bytes(prefix).length+2,vault,sid,null);
        String result=prefix+chosen.replace("【核定档案 · 身份与关系】","【固定身份 · 无迁入档案】");
        require(MemorySearch.fits(result,budget));return result;
    }
}
