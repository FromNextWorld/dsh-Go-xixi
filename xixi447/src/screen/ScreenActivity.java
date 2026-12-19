package io.xixi.go447.local;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.Typeface;
import io.xixi.go447.PairScope;
import java.util.UUID;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import static io.xixi.go447.local.BowlJson.require;

/** Non-exported. No frame, answer, phone session ID or grant is sent in an Intent. */
public final class ScreenActivity extends Activity {
    private static String ticket,room;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile boolean foreground,leaving,focused;
    private volatile ScreenSession run;
    private String sid;
    private TextView state,digits;
    private Button begin;
    private CheckBox model;
    private LinearLayout column;
    public static synchronized void open(Activity a,String id)throws Exception{
        require(a.hasWindowFocus()&&!a.isFinishing()&&!a.getSystemService(KeyguardManager.class).isDeviceLocked());
        require(PairScope.watermark(id)>=0);PairScope.idle(id,()->{});
        room=id;ticket=UUID.randomUUID().toString();
        a.startActivity(new Intent(a,ScreenActivity.class).putExtra("ticket",ticket));
    }
    private static synchronized String take(String nonce){
        if(ticket==null||!ticket.equals(nonce))return null;
        String id=room;room=null;ticket=null;return id;
    }
    private boolean guard(){
        ScreenSession s=run;
        try{
            if(leaving||sid==null||(s!=null&&(!foreground||!focused))
                ||getSystemService(KeyguardManager.class).isDeviceLocked()||PairScope.watermark(sid)<0)return false;
            PairScope.idle(sid,()->{});return DailyAndroid.open(this).idleForScreen(sid);
        }catch(Exception e){return false;}
    }
    private boolean here(){return foreground&&hasWindowFocus()&&guard();}
    private int px(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private <T extends TextView> T add(T view,String text,int size){
        view.setSaveEnabled(false);view.setText(text);view.setTextSize(size);view.setTextColor(0xff193749);
        view.setPadding(px(10),px(10),px(10),px(10));view.setFilterTouchesWhenObscured(true);
        column.addView(view,LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
        return view;
    }
    private Button action(String label,Runnable action){
        Button button=add(new Button(this),label,16);button.setAllCaps(false);
        button.setOnClickListener(v->action.run());return button;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if((e.getFlags()&3)==0)return super.dispatchTouchEvent(e);
        stop();return true;
    }
    private void begin(){
        if(run!=null||!here()||!model.isChecked()||!focused)return;
        try{
            String memo=DailyAndroid.open(this).projected(sid);
            run=new ScreenSession(memo,this::guard,SystemClock::elapsedRealtime,ScreenGate.PORT,false,ScreenGate.PROCESS_MS);
            model.setChecked(false);model.setEnabled(false);begin.setEnabled(false);
            state.setText("正在核对官方账号的实时图片能力…");
            run.start();ui.post(tick);
        }catch(Exception denied){state.setText("未开启。请先在本应用登录、开启已核记忆、暂停文字问答并保持原电脑配对。");}
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            ScreenSession r=run;
            if(r==null||leaving)return;
            if(!r.valid()){stop();return;}
            String key=r.token();
            if(!key.isEmpty()){
                digits.setText(key.substring(0,16)+"\n"+key.substring(16));
                String end=new SimpleDateFormat("HH:mm:ss",Locale.CHINA).format(new Date(r.until));
                state.setText("仅输入在已核对的电脑窗口，切勿分享。"+end+" 前限一题，离页失效。");
            }else if(r.spent()){
                digits.setText("");state.setText("授权已使用。等待本题回执，关闭页面可中止等待。");
            }
            ui.postDelayed(this,200);
        }
    };
    private void stop(){
        leaving=true;ui.removeCallbacks(tick);
        ScreenSession s=run;run=null;
        if(digits!=null)digits.setText("");
        if(s!=null)s.close();
        if(state!=null){
            state.setText(s!=null&&s.spent()?"单题已结束，不会重投。请查看电脑端核验结果。":"已关闭。未核实目录、授权失效或主动结束均不会提交题图。");
            begin.setEnabled(false);model.setEnabled(false);
        }
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        sid=take(getIntent().getStringExtra("ticket"));if(sid==null||!guard()){finish();return;}
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(0xfff2f9f8);
        column=new LinearLayout(this);column.setOrientation(LinearLayout.VERTICAL);column.setPadding(px(12),px(10),px(12),px(20));
        scroll.addView(column);setContentView(scroll);
        add(new TextView(this),"单次看屏",23).setTypeface(Typeface.DEFAULT_BOLD);
        add(new TextView(this),"只收你从电脑主动交付的一张图片和一道题。独立授权最长十分钟，离开、锁屏或撤销即停。仅回环通信，不主动截屏或点击。",16);
        add(new TextView(this),"题图、问题和已核人设将交给官方账号模型，可能耗用额度。不会写入手机记录、附件或 Files。服务商可能保留已发内容，取消无法追回。",16);
        model=add(new CheckBox(this),"本人同意仅此一题，使用 "+Target211.CHOICE,15);
        state=add(new TextView(this),"默认关闭。先暂停文字问答，确认电脑没有未决任务。",16);
        digits=add(new TextView(this),"",20);digits.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        digits.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        digits.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        begin=action("核验目录并开放单次收图",this::begin);begin.setEnabled(false);
        model.setOnCheckedChangeListener((v,on)->begin.setEnabled(!leaving&&run==null&&on));
        action("撤销并返回",()->{stop();finish();});
    }
    @Override public void onWindowFocusChanged(boolean value){
        super.onWindowFocusChanged(value);focused=value;if(!value&&run!=null)stop();
    }
    @Override protected void onResume(){super.onResume();foreground=true;}
    @Override protected void onPause(){foreground=false;if(model!=null)model.setChecked(false);if(run!=null)stop();super.onPause();}
    @Override protected void onDestroy(){stop();super.onDestroy();}
}
