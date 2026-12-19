package io.xixi.go447.local;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import io.xixi.go447.PairScope;
import static io.xixi.go447.local.BowlJson.require;

/** This page never starts a plugin or sends a question. No inbound text or session IDs. */
public final class MemoryActivity extends Activity {
    private static final int EXPORT=41,IMPORT=42,SEA=0xff086c68,INK=0xff142e3a;
    private static String ticket,room;
    private static final ExecutorService io=Executors.newSingleThreadExecutor();
    private String sid;
    private DailyInbox box;
    private LinearLayout panel;
    private Button out,in,on,off,check;
    private TextView state,info,key;
    private boolean busy;
    private int picker;
    private final ArrayList<Button> controls=new ArrayList<>();
    public static synchronized void open(Activity a,String id)throws Exception{
        require(a.hasWindowFocus()&&!a.isFinishing()&&!a.getSystemService(KeyguardManager.class).isDeviceLocked());
        PairScope.idle(id,()->{});
        ticket=UUID.randomUUID().toString();room=id;
        a.startActivity(new Intent(a,MemoryActivity.class).putExtra("ticket",ticket));
    }
    private static synchronized String take(String id){
        if(ticket==null||!ticket.equals(id))return null;
        String prior=room;room=ticket=null;return prior;
    }
    private int px(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView line(String s,int n,boolean strong){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(n);t.setTextColor(strong?SEA:INK);
        if(strong)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSaveEnabled(false);t.setPadding(0,px(8),0,px(8));panel.addView(t);return t;
    }
    private Button action(String s,Runnable r){
        Button b=new Button(this);b.setText(s);b.setTextColor(INK);b.setAllCaps(false);
        b.setFilterTouchesWhenObscured(true);b.setMinHeight(px(50));b.setSaveEnabled(false);
        b.setOnClickListener(v->{if(!busy&&picker==0&&hasWindowFocus()&&unlocked())r.run();});
        panel.addView(b);controls.add(b);return b;
    }
    private boolean unlocked(){return !isFinishing()&&!isDestroyed()&&!getSystemService(KeyguardManager.class).isDeviceLocked();}
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if((e.getFlags()&3)==0)return super.dispatchTouchEvent(e);
        MotionEvent c=MotionEvent.obtain(e);c.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(c);c.recycle();return true;
    }
    private void select(int code){
        Intent i=new Intent(code==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .setType(code==EXPORT?"application/octet-stream":"*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        if(code==EXPORT)i.putExtra(Intent.EXTRA_TITLE,"XixiGo447-Import.spki");
        try{picker=code;startActivityForResult(i,code);}
        catch(Exception unavailable){picker=0;info.setText("系统文件选择器不可用，请稍后重试。");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(picker==0||picker!=code)return;
        picker=0;
        Uri uri=data==null?null:data.getData();
        if(result!=RESULT_OK||uri==null||!"content".equals(uri.getScheme())||!unlocked()){
            info.setText("未选择本机文件，未更改设置。");return;
        }
        run(code==EXPORT?"export":"install",uri);
    }
    private void run(String op,Uri uri){
        if(busy)return;
        busy=true;for(Button b:controls)b.setEnabled(false);
        info.setText("正在核对本机记录…");
        io.execute(()->{
            String note="",fp="";
            try{
                PairScope.idle(sid,()->{});
                if("export".equals(op)){
                    byte[] der=box.memoryAction(sid,op,null);
                    try(OutputStream s=getContentResolver().openOutputStream(uri,"wt")){require(s!=null);s.write(der);s.flush();}
                    fp=MemoryPack.sha(der);note="已导出公钥。请逐位核对指纹，私钥留在本机。";
                }else if("install".equals(op)){
                    byte[] sealed;
                    try(InputStream stream=getContentResolver().openInputStream(uri)){sealed=MemoryPack.read(stream);}
                    box.memoryAction(sid,op,sealed);
                    note="已核验并导入。请确认使用范围后再开启。";
                }else if("on".equals(op)||"off".equals(op)){
                    box.memoryAction(sid,op,null);
                    note="on".equals(op)?"已开启记忆。返回主页，点手机问答，另行核准。":"已停用记忆和问答。手动传字仍可用，账号可单独退出。";
                }else note="已重新读取本机加密记录。";
            }catch(Exception e){note="未完成。请检查原配对、在途消息和所选文件。可继续手动传字。";}
            Map<String,Object> s=null;
            try{PairScope.idle(sid,()->{});s=box.inspectMemory(sid);PairScope.idle(sid,()->{});}
            catch(Exception bad){s=null;}
            final String message=note,hash=fp;final Map<String,Object> result=s;
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                busy=false;check.setEnabled(true);info.setText(message);
                if(!hash.isEmpty())key.setText("公钥 SHA256\n"+hash);
                if(result==null){
                    state.setText("核验未通过或有问答在途。请回主页确认并暂停问答，核对原配对和密封包。可选手动传字。");
                    off.setEnabled(true);in.setEnabled(true);out.setEnabled(true);return;
                }
                boolean ok=Boolean.TRUE.equals(result.get("verified")),enabled=Boolean.TRUE.equals(result.get("enabled"));
                boolean idle=!Boolean.TRUE.equals(result.get("pending"));
                state.setText("配对 "+sid.substring(0,6)+" · "+(enabled?"记忆已开启":"记忆未开启")+
                    "\n"+(ok?"已核验 "+result.get("count")+" 条资料":"尚未导入")+
                    " · 同配对成功问答 "+result.get("eligible")+" 条\n"+(idle?"无在途问答":"有在途问答，请等待"));
                out.setEnabled(idle);in.setEnabled(idle&&!ok);on.setEnabled(idle&&ok&&!enabled);off.setEnabled(idle&&enabled);
            });
        });
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        sid=take(getIntent().getStringExtra("ticket"));if(sid==null||!unlocked()){finish();return;}
        try{box=DailyAndroid.open(this);}catch(Exception denied){finish();return;}
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xfff2f9f8);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(px(18),px(18),px(18),px(24));
        scroll.addView(panel);setContentView(scroll);
        line("希希的记忆接续",24,true);
        state=line("正在核验…",17,true);info=line("",15,false);
        check=action("重新核验本机记忆",()->run("check",null));
        line("确认旧端没有未决问题，原电脑蓝窗已与本应用重新核对。只导出本包新公钥，逐位核对指纹，由原电脑保护库重新密封。旧包和旧密钥不通用。",15,false);
        out=action("确认原电脑和未决状态，导出新公钥",()->select(EXPORT));key=line("",14,false);key.setTypeface(Typeface.MONOSPACE);
        in=action("我已核对新公钥，导入新密封包",()->select(IMPORT));
        line("开启后，手机会为每个新问题选取身份关系、旧资料和此配对历次成功问答的相关片段，连同最近至多四轮交给同一 DeepSeek 官方账号模型。手动传字和图片不参与。问答另需双方核准。",15,false);
        on=action("本人同意，开启记忆接续",()->run("on",null));
        off=action("停止使用记忆并暂停问答",()->run("off",null));
        line("停用保留本机的加密资料与原问答。返回主页可继续手动传字。",14,false);
        controls.remove(action("返回随行主页",this::finish));
        run("check",null);
    }
}
