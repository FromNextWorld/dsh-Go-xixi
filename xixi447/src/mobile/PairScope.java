package io.xixi.go447;
import static io.xixi.go447.BowlJson.*;
/** Internal 363 approval checks; never implemented by Binder, an intent or a remote caller. */
public final class PairScope {
    private static volatile DmStore phone;
    static void attach(DmStore store){phone=store;}
    public static long watermark(String sessionId){
        DmStore s=phone;if(s==null)return -1;
        synchronized(s){
            if(!s.enabled()||!s.lasting()||!s.current().id.equals(sessionId))return -1;
            return s.size();
        }
    }
    public interface Change {void apply()throws Exception;}
    public static void idle(String room,Change change)throws Exception{
        DmStore s=phone;require(s!=null);
        synchronized(s){
            require(s==phone&&!s.broken()&&s.lasting()&&s.current().id.equals(room)&&s.turn().isEmpty());
            change.apply();
        }
    }
    public static long date(String room,String id,long seq,String inputHash)throws Exception{
        DmStore s=phone;if(s==null)return -1;
        synchronized(s){
            if(s!=phone||s.broken()||!s.lasting()||!s.current().id.equals(room))return -1;
            java.util.Map<String,Object> row=s.find(id);
            if(row==null||num(row,"seq")!=seq||!"pc".equals(row.get("from"))||!"manual".equals(row.get("kind"))
                ||!DailyDrive.sha256(str(row,"text")).equals(inputHash))return -1;
            return num(row,"at");
        }
    }
    public static long untilMs(String sessionId){return watermark(sessionId)<0?-1:Long.MAX_VALUE;}
}
