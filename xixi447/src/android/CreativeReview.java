package io.xixi.go447;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.text.InputFilter;
import java.util.Map;
import static io.xixi.go447.BowlJson.*;

/** Only a foreground, unlocked, explicit touch can seal one visible request. */
final class CreativeReview {
    private final MainActivity screen;
    private AlertDialog dialog;
    CreativeReview(MainActivity owner){screen=owner;}
    void dismiss(){if(dialog!=null){AlertDialog d=dialog;dialog=null;d.dismiss();}}
    private void button(AlertDialog d,int which,Runnable run){
        Button b=d.getButton(which);
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v->{
            if(dialog!=d||!screen.creativeForeground()||!d.isShowing()||!d.getWindow().getDecorView().hasWindowFocus())return;
            dismiss();run.run();
        });
    }
    static String label(String tool){
        switch(tool){
            case "image": return "图片";
            case "meme": return "表情包";
            case "video": return "视频";
            case "game": return "单文件小游戏";
            default: return "未知";
        }
    }
    static String progress(String state){
        switch(state){
            case "sealed": return "手机已授权，等待家机收件";
            case "queued": return "家机已收件，尚未证实生成";
            case "taken": return "已交给指定会话，等待取件";
            case "denied": return "已拒绝";
            case "expired": return "本次授权已过期";
            case "declined": return "家机已停止取件";
            case "ready": return "已验收回件，原件可在蓝窗保存";
            default: return "未取得确定回执，勿重复投递";
        }
    }
    private void askForLane(Engine engine)throws Exception{
        final Object token=engine.creativeOffer();
        AlertDialog d=dialog=new AlertDialog.Builder(screen).setTitle("允许本次创作收发？")
            .setMessage("只通过当前长期配对的蓝窗收发创作任务。仅限本次前台连接，最多 10 分钟，离页或断线即停。"
              +"不带聊天、记忆、账号或屏幕内容。每单都要在手机再次确认。家机生成还需另行放行。")
            .setNegativeButton("取消",null).setPositiveButton("允许本次收发",null).create();
        d.setOnDismissListener(x->{if(dialog==d){dialog=null;engine.creativeClose();}});
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();
        button(d,DialogInterface.BUTTON_POSITIVE,()->{
            try{
                require(screen.creativeForeground());engine.creativeAllow(token);
                screen.note("创作收发已启用。从配对蓝窗送本单，再从管理进入创作确认。");
            }catch(Exception invalid){engine.creativeClose();screen.note("本次许可已失效，未交单。");}
        });
    }
    void open(Engine engine){
        if(!screen.creativeForeground()||!screen.hasWindowFocus()||dialog!=null)return;
        if(!engine.creativeArmed()){
            try{askForLane(engine);}catch(Exception denied){dismiss();screen.note("请先确认长期配对，等待在途问答结束。");}
            return;
        }
        if(!engine.creativeAvailable()){screen.note("须连接已单独支持创作的配对蓝窗。没有提交任务。");return;}
        try{
            Map<String,Object> r=engine.creativeReview();
            if(r.isEmpty()){screen.note("请先从配对蓝窗点「创作」发一条指令");return;}
            present(engine,r);
        }catch(Exception unavailable){dismiss();screen.note("请先核对长期配对、原窗连接和本机记录");}
    }
    private void present(Engine engine,Map<String,Object> r)throws Exception{
            boolean pending=Boolean.TRUE.equals(r.get("pending")),reuse="reuse".equals(r.get("permit"));
            String p=str(r,"phone");
            String policy=reuse?"只取现成表情，不调用模型":"仅允许生成一份，禁止付费或扣点。家机还要逐单放行";
            boolean idea=Boolean.TRUE.equals(r.get("idea"));
            String pick=Creation.idea(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)).brief;
            String title="10".equals(pick)?"晚安":"08".equals(pick)?"休息一下":"吃饭啦";
            String body=(idea?"希希提议 · 手机按时段选图，未调用模型\n":Boolean.TRUE.equals(r.get("local"))?"手机手动发起 · 本机规则选取\n":"来自配对蓝窗的人工指令\n")+label(str(r,"tool"))+" · "+str(r,"brief")+
                "\n\n"+policy+"。只交本条，不带聊天或记忆。\n\n原号 "+str(r,"id")+
                "\n\n仅交 "+Creation.HOME+"\n核对家机 SHA-256\n"+str(r,"home")+
                (p.isEmpty()?"":"\n\n手机 SHA-256\n"+p)+
                (pending?"\n\n核对指纹后才允许。授权半小时内一次，已交出的任务不能远程撤回。":"\n\n"+progress(str(r,"state"))+" · 在蓝窗按原号查询");
            if(pending)body+="\n请在本轮 90 秒内确认，离页、返回或断线即作废。";
            if(!pending&&!p.isEmpty())body+="\n\n希希提议  "+pick+" · "+title+"\n按手机时段选取，确认后才取图。";
            AlertDialog.Builder builder=new AlertDialog.Builder(screen).setTitle(pending?"确认本次创作":"最近一单")
                .setMessage(body).setNegativeButton("返回",null);
            if(pending)builder.setNeutralButton("拒绝",null).setPositiveButton(reuse?"只取这张":"允许生成一次",null);
            else if(!p.isEmpty())builder.setPositiveButton("手机新建",null).setNeutralButton("看提议",null);
            AlertDialog d=dialog=builder.create();d.setOnDismissListener(x->{if(dialog==d){if(pending)engine.creativeLeave();dialog=null;}});
            d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            d.show();
            if(pending){
                button(d,DialogInterface.BUTTON_NEUTRAL,()->decide(engine,r,false));
                button(d,DialogInterface.BUTTON_POSITIVE,()->decide(engine,r,true));
            }else if(!p.isEmpty()){
                button(d,DialogInterface.BUTTON_POSITIVE,()->compose(engine,(String)r.get("room")));
                button(d,DialogInterface.BUTTON_NEUTRAL,()->{
                    try{present(engine,engine.creativeSuggest(str(r,"room"),str(r,"id"),pick));}
                    catch(Exception e){screen.note("本轮提议已变化或过期，请重新查看。");}
                });
            }
    }
    private void compose(Engine engine,String room){
        if(!screen.creativeForeground())return;
        EditText input=screen.field("表情 我困了");
        input.setSaveEnabled(false);input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        input.setImeOptions(input.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});input.setSingleLine(true);
        AlertDialog d=dialog=new AlertDialog.Builder(screen).setTitle("只用这一句选工具")
            .setMessage("输入「表情 我困了」可从现图中挑一张。也可用「生图 题材」「新表情 短句」「做视频 题材」「做游戏 玩法」。\n仅本机规则匹配，下一步确认后才发送。")
            .setView(input).setNegativeButton("取消",null).setPositiveButton("看本单",null).create();
        d.setOnDismissListener(x->{if(dialog==d)dialog=null;});
        d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);d.show();
        button(d,DialogInterface.BUTTON_POSITIVE,()->{
            try{
                require(screen.creativeForeground());
                present(engine,engine.creativeTurn(room,input.getText().toString().trim()));
            }catch(Exception denied){dismiss();screen.note("未选中工具，或还有待核对的原号。未提交。");}
        });
    }
    private void decide(Engine engine,Map<String,Object> r,boolean allow){
        try{
            require(screen.creativeForeground());
            engine.creativeDecision(r,allow);
            screen.note(allow?"已授权这一单。首次接入从管理进入创作核对手机指纹":"已拒绝，本单不会交出");
        }catch(Exception invalid){screen.note("指令已变化、超时或断线，请重新核对原号");}
    }
}
