package io.xixi.go447;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.security.keystore.*;
import android.system.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.security.*;
import java.text.SimpleDateFormat;
import java.util.*;
import javax.crypto.*;
import static io.xixi.go447.BowlJson.*;

public final class MainActivity extends Activity {
    private static final int BG=0xfff4f7f6, WHITE=0xffffffff, DARK=0xff173834, MUTED=0xff496963,
        TEAL=0xff00776c, TINT=0xffd3f3e7, RED=0xffa44636;
    private static final String KEY="xixi-go447-v1";
    private static volatile Engine engine;
    private static DmTailNet network;
    private static volatile DailyDrive drive;
    static volatile boolean serviceError;
    static Engine instance(){return engine;}
    private boolean requesting,afterPair,startedService,reviewing;
    private Button renew,daily,memory;
    private boolean resumed;
    private long memoryDebounceUntil;
    private String memoryRoom="";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile boolean visible;
    
    boolean here(){
        return visible&&!isDestroyed()&&!isFinishing()&&!getSystemService(KeyguardManager.class).isDeviceLocked();
    }
    private LinearLayout root,entry,approval,conversation,bubbles;
    private TextView status,help,info,sas,empty;
    private Button pause,revoke,yes,send;
    private EditText locator,draft;
    private ScrollView scroll;
    private String shown="",lastID="";
    private int through=-1;
    private final DmCore.Draft revision=new DmCore.Draft();

    private static synchronized void boot(Context app)throws Exception{
        if(engine!=null)return;
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        File dir=new File(app.getNoBackupFilesDir(),"go447");
        if(!ks.containsAlias(KEY)){
            require(!new File(dir,"phone.v1").exists());
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            g.generateKey();
        }
        SecretKey k=(SecretKey)ks.getKey(KEY,null);
        DmStore store=new DmStore(dir,k,false,d->{
            FileDescriptor fd=Os.open(d.getAbsolutePath(),OsConstants.O_RDONLY,0);
            try{Os.fsync(fd);}finally{Os.close(fd);}
        });
        network=new DmTailNet(app);Engine next=new Engine(false,store,network);
        PairScope.attach(store);
        try{
            drive=new DailyDrive(store,new DailyAdapter(io.xixi.go447.local.DailyAndroid.open(app)));
            next.attach(drive);drive.start();
        }catch(Exception unavailable){drive=null;} // Storage or missing provider never disables manual messaging.
        engine=next;new Thread(next,"direct-text").start();
    }
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    LinearLayout line(boolean vertical){
        LinearLayout l=new LinearLayout(this);l.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)l.setGravity(Gravity.CENTER_VERTICAL);return l;
    }
    void add(LinearLayout p,View v,int w,int h,float weight,int top){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w,h,weight);lp.topMargin=dp(top);p.addView(v,lp);
    }
    void add(LinearLayout p,View v,int top){add(p,v,-1,-2,0,top);}
    TextView label(String text,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setLineSpacing(dp(2),1);return v;
    }
    Button button(String text,boolean primary,View.OnClickListener click){
        Button b=new Button(this);b.setText(text);b.setTextSize(15);b.setAllCaps(false);
        b.setTextColor(primary?WHITE:TEAL);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(13),dp(9),dp(13),dp(9));b.setBackground(bg(primary?TEAL:0,13));
        b.setFilterTouchesWhenObscured(true);b.setOnClickListener(click);return b;
    }
    EditText field(String hint){
        EditText e=new EditText(this);e.setHint(hint);e.setHintTextColor(MUTED);e.setTextColor(DARK);
        e.setPadding(dp(14),dp(12),dp(14),dp(12));e.setBackground(bg(WHITE,14));
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);return e;
    }
    void note(String text){Toast.makeText(this,text,Toast.LENGTH_SHORT).show();}
    void hide(EditText e){getSystemService(InputMethodManager.class).hideSoftInputFromWindow(e.getWindowToken(),0);}
    void startPair(){
        try{
            String code=locator.getText().toString();Route r=network.decode(code);
            engine.pair(r);hide(locator);locator.setText("");help.setText("");refresh();
        }catch(Engine.NetworkIssue e){help.setText(e.getMessage());}
        catch(Exception e){help.setText("请核对电脑上的 8 位连接码，再试一次");}
    }
    void enableAway(){
        if(!here()||requesting)return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=
                android.content.pm.PackageManager.PERMISSION_GRANTED){
            requesting=true;
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},362);return;
        }
        try{
            if(!getSystemService(NotificationManager.class).areNotificationsEnabled()){
                note("请允许离页收发通知，当前仅在本页连接");return;
            }
            engine.keepAway(true);startLane();
        }catch(Exception error){serviceError=true;note("暂不能离页收发，请留在本页");}
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code!=362)return;
        requesting=false;
        if(results.length>0&&results[0]==android.content.pm.PackageManager.PERMISSION_GRANTED)enableAway();
        else note("未允许通知，当前仅在本页连接");
    }
    private void startLane(){
        if(!visible)return;startedService=true;serviceError=false;
        try{startForegroundService(new Intent(this,TextService.class));}
        catch(Exception blocked){serviceError=true;}
    }
    private void stopLane(){
        startedService=false;stopService(new Intent(this,TextService.class));
    }
    private void archive(){
        new Thread(()->{
            try{
                List<Map<String,Object>> rows=engine.phoneStore().past();
                if(rows.isEmpty()){ui.post(()->note("还没有已解除的会话"));return;}
                String[] names=new String[rows.size()];
                for(int i=0;i<rows.size();i++)names[i]=date(num(rows.get(i),"at"),"yyyy-MM-dd HH:mm")+"   ·   "+num(rows.get(i),"size")+" 条";
                ui.post(()->{
                    if(!here())return;
                    new AlertDialog.Builder(this).setTitle("本机加密历史").setItems(names,(d,n)->
                        historyPage((String)rows.get(n).get("room"),Integer.MAX_VALUE)).setNegativeButton("返回",null).show();
                });
            }catch(Exception e){ui.post(()->note("本机记录不可读"));}
        },"direct-archives").start();
    }
    private void historyPage(String room,int before){
        new Thread(()->{
            try{
                List<Map<String,Object>> rows=engine.phoneStore().archive(room,before);
                StringBuilder b=new StringBuilder();int first=0;
                for(Map<String,Object> m:rows){
                    if(first==0)first=(int)num(m,"seq");
                    b.append("pc".equals(m.get("from"))?"电脑":"final".equals(m.get("kind"))?"内置引擎 · "+m.get("source"):"手机手输")
                        .append("   ").append(date(num(m,"at"),"MM/dd HH:mm")).append("\n").append(str(m,"text")).append("\n\n");
                }
                final int start=first;
                ui.post(()->{
                    if(!here())return;
                    AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle("本机历史 · 只读").setMessage(b.toString())
                        .setNegativeButton("关闭",null);
                    if(start>1)builder.setPositiveButton("更早记录",(d,n)->historyPage(room,start-1));
                    AlertDialog dialog=builder.create();dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);dialog.show();
                });
            }catch(Exception invalid){ui.post(()->note("无法核对本机记录"));}
        },"direct-read").start();
    }
    private void extend(){
        if(!here()||!hasWindowFocus())return;
        new AlertDialog.Builder(this).setTitle("仅限这台电脑长期收发")
            .setMessage("保持原会话、原密钥和文字记录。双方都要确认。离页时会显示收发通知，问答需另行批准。")
            .setNegativeButton("取消",null).setPositiveButton("确认续期",(d,w)->{
                try{boolean first=!engine.view().longTerm;engine.renew();afterPair=first;refresh();}catch(Exception failed){note("请先恢复配对或检查本机时间");}
            }).show();
    }
    private void review(){
        if(!here()||drive==null){note("手机问答暂不可用，手输不受影响");return;}
        try{
            Engine.View v=engine.view();
            if(v.waiting&&!"recover".equals(v.phase)){note("请等待当前原号完成，或选择暂停问答");return;}
            DmStore local=engine.phoneStore();String id=local.current().id;long seq=PairScope.watermark(id);
            require(seq>=0&&hasWindowFocus());
            drive.review(true);reviewing=true;
            io.xixi.go447.local.DailyAndroid.review(this,id,seq);
        }catch(Exception failed){reviewing=false;drive.review(false);note("请先确认两端长期配对");}
    }
    // Handle only the user's click on the foreground page. Never queue or replay a launch on focus changes.
    private void openMemory(){
        if(SystemClock.elapsedRealtime()<memoryDebounceUntil)return;
        if(!resumed||!here()){note("请解锁并回到直连主页");return;}
        if(!hasWindowFocus()){note("主页还没获得焦点，请再点一次");return;}
        if(engine==null||drive==null){note("本机记录尚未就绪");return;}
        String room=memoryRoom;
        try{
            DmStore s=engine.phoneStore();
            synchronized(s){
                if(s.broken()){note("本机记录暂不可读");return;}
                if(room.isEmpty()||!s.lasting()||!room.equals(s.current().id)){
                    note("原长期配对已变化，请核对电脑");return;
                }
                if(!s.turn().isEmpty()){note("有问答在途，请等待完成或暂停问答");return;}
            }
            // MemoryActivity.open rechecks focus, lock, pair and idle before issuing a single-use ticket.
            io.xixi.go447.local.MemoryActivity.open(this,room);
            memoryDebounceUntil=SystemClock.elapsedRealtime()+1200;
        }catch(Exception unavailable){
            if(!resumed||!here()){note("请解锁并回到直连主页");return;}
            if(!hasWindowFocus()){note("主页还没获得焦点，请再点一次");return;}
            note("记忆页未打开，请核对配对和在途状态后重试");
        }
    }
    private final CreativeReview creativeReview=new CreativeReview(this);
    boolean creativeForeground(){return resumed&&here();}
    private void options(){
        if(!here()||!hasWindowFocus()||engine==null)return;
        try{
            Engine.View v=engine.view();List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
            if(v.longTerm&&!v.paused&&!v.expired){
                if(!v.connected&&!v.renewing){labels.add("重核原电脑配对");actions.add(this::extend);}
                labels.add(v.service?"关闭离页收发":"开启离页收发（显示通知）");
                actions.add(()->{try{if(v.service){engine.keepAway(false);stopLane();}else enableAway();}
                    catch(Exception denied){note("操作未完成");}});
                if(drive!=null){
                    labels.add("仅暂停手机问答");actions.add(()->stopDaily(false));
                    labels.add("撤销问答授权");actions.add(()->stopDaily(true));
                }
            }
            if(v.longTerm&&!v.paused&&!v.expired&&!v.fault&&!v.asked&&!v.waiting&&drive!=null){
                labels.add("单次看屏 · 另行批准");
                actions.add(()->{try{io.xixi.go447.local.ScreenActivity.open(this,memoryRoom);}
                    catch(Exception denied){note("请先解锁、核对原配对并等待在途问答结束");}});
            }
            if(v.longTerm&&v.connected&&!v.paused&&!v.expired&&!v.renewing&&!v.fault){
                if(engine.creativeArmed()){
                    labels.add("关闭本次创作收发");
                    actions.add(()->{engine.creativeClose();creativeReview.dismiss();note("创作收发已关闭。已交出的任务不能撤回。");});
                }
                labels.add(engine.creativeArmed()?"创作 · 本轮单独确认":"创作 · 单独启用收发");
                actions.add(()->{if(creativeForeground()&&engine!=null)creativeReview.open(engine);});
            }
            if(v.paired){labels.add("解除电脑配对");actions.add(this::remove);}
            labels.add("查看已解除的本机历史");actions.add(this::archive);
            labels.add("官方账号与许可");actions.add(()->startActivity(new Intent(this,io.xixi.go447.local.AccountActivity.class)));
            new AlertDialog.Builder(this).setTitle("收发管理").setItems(labels.toArray(new String[0]),(d,i)->{
                d.dismiss();ui.post(()->{if(here())actions.get(i).run();});
            }).setNegativeButton("返回",null).show();
        }catch(Exception err){note("管理入口暂不可用");}
    }
    private void stopDaily(boolean revoke){
        new AlertDialog.Builder(this).setTitle(revoke?"撤销手机问答？":"暂停手机问答？")
            .setMessage("正在处理的题目不再回传，已保存的历史保留。已有外部请求无法保证撤回。")
            .setNegativeButton("取消",null).setPositiveButton("确认",(d,n)->{
                try{drive.cancel(revoke);note("本机已关闭问答");}
                catch(Exception failed){note("请核对停用状态");}
            }).show();
    }
    void stopOrRestart(){
        try{Engine.View v=engine.view();
            if(v.active||v.renewing){afterPair=false;engine.cancelOffer();}
            else{engine.pause(!v.paused);if(!v.paused)stopLane();}
            refresh();}
        catch(Exception e){note("本地保存失败，连接已断开");}
    }
    void remove(){
        new AlertDialog.Builder(this).setTitle("撤销这次配对？")
            .setMessage("此电脑不能再接入，文字归入本机加密历史，原记录保留。请在电脑端也解除。")
            .setNegativeButton("取消",null).setPositiveButton("解除配对",(d,w)->{
                try{engine.revoke();stopLane();afterPair=false;draft.setText("");bubbles.removeAllViews();lastID="";refresh();}
                catch(Exception err){note("撤销未完成，请检查本机存储");}
            }).show();
    }
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root=line(true);root.setPadding(dp(18),dp(10),dp(18),dp(14));root.setBackgroundColor(BG);
        LinearLayout header=line(false);
        add(header,label("希希随行",20,DARK,true),0,-2,1,0);
        add(header,button("账号",false,v->startActivity(new Intent(this,io.xixi.go447.local.AccountActivity.class))),-2,-2,0,0);
        revoke=button("管理",false,v->options());
        pause=button("暂停",false,v->stopOrRestart());
        add(header,pause,-2,-2,0,0);add(header,revoke,-2,-2,0,0);add(root,header,0);
        status=label("正在打开本机加密记录…",14,MUTED,false);add(root,status,3);
        info=label("",12,MUTED,false);add(root,info,4);
        renew=button("与原电脑确认长期使用",true,v->extend());add(root,renew,7);
        LinearLayout shortcuts=line(false);
        daily=button("开启手机问答",false,v->review());
        memory=button("记忆接续",false,v->openMemory());
        memory.setBackground(bg(TINT,13));memory.setMinHeight(dp(48));
        add(shortcuts,daily,0,-2,1,0);add(shortcuts,memory,-2,-2,0,0);add(root,shortcuts,1);
        entry=line(true);add(root,entry,14);
        add(entry,label("连接我的电脑",19,DARK,true),8);
        add(entry,label("保持 Tailscale 开启，在电脑上选择这台手机并开始配对。",15,MUTED,false),7);
        locator=field("8 位连接码");locator.setSingleLine(true);locator.setInputType(InputType.TYPE_CLASS_NUMBER);
        locator.setFilters(new InputFilter[]{new InputFilter.LengthFilter(8)});locator.setTextSize(22);
        locator.setGravity(Gravity.CENTER);locator.setLetterSpacing(.12f);
        locator.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_DONE){startPair();return true;}return false;});
        add(entry,locator,16);add(entry,button("连接并核对",true,v->startPair()),10);
        help=label("",14,RED,false);add(entry,help,10);
        approval=line(true);add(root,approval,24);
        sas=label("",28,TEAL,true);sas.setGravity(Gravity.CENTER);add(approval,sas,12);
        yes=button("两屏相同，同意配对",true,v->{
            try{engine.approve(shown);afterPair=true;refresh();}catch(Exception e){note("核对已过期，请重新配对");}
        });add(approval,yes,18);
        add(approval,label("仅在本人面前的两屏核对码完全一致时同意。仅限这台电脑长期收发。离页时显示通知，问答另行批准。",14,MUTED,false),12);
        conversation=line(true);add(root,conversation,-1,0,1,12);
        scroll=new ScrollView(this);bubbles=line(true);scroll.addView(bubbles);scroll.setFillViewport(true);
        add(conversation,scroll,-1,0,1,0);
        empty=label("在这里输入第一句，或等电脑发来消息。",14,MUTED,false);add(conversation,empty,4);
        LinearLayout composer=line(false);draft=field("发给电脑");draft.setMinLines(1);draft.setMaxLines(4);
        draft.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        draft.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2000)});
        draft.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence c,int i,int n,int a){}
            public void onTextChanged(CharSequence c,int i,int b,int n){revision.changed();}
            public void afterTextChanged(Editable s){}
        });
        add(composer,draft,0,-2,1,0);add(composer,new View(this),dp(8),1,0,0);
        send=button("发送",true,v->{
            try{engine.send(draft.getText().toString(),revision.version(),null);refresh();}
            catch(Exception e){note("请检查连接和文字，草稿已保留");}
        });
        sendImage=button("图片",false,v->{});add(composer,send,-2,-2,0,0);add(conversation,composer,10);
        for(View v:new View[]{pause,revoke,renew,daily,memory,info,entry,approval,conversation})v.setVisibility(View.GONE);
        setContentView(root);
        new Thread(()->{
            try{boot(getApplicationContext());ui.post(()->{if(visible){engine.foreground(true);refresh();}});}
            catch(Exception e){ui.post(()->status.setText("本机密钥或记录不可读，已停止。请检查设备存储。"));}
        },"direct-storage").start();
    }
    void show(View v,boolean value){v.setVisibility(value?View.VISIBLE:View.GONE);}
    String date(long ms,String fmt){return new SimpleDateFormat(fmt,Locale.CHINA).format(new Date(ms));}
    void refresh(){
        if(!visible||engine==null)return;
        try{
            Engine.View v=engine.view();status.setText(v.status);status.setTextColor(v.connected?TEAL:MUTED);
            if(afterPair&&v.longTerm){afterPair=false;enableAway();}
            if(!v.background)startedService=false;
            if(v.background&&!v.service&&!startedService)startLane();
            show(info,v.paired||v.active);
            String policy=v.longTerm?"长期配对 · "+(v.service?"离页收发中":serviceError?"仅本页，通知未启动":"仅本页"):"原许可至 "+date(v.until,"MM/dd HH:mm");
            info.setText(v.paired?"电脑 "+v.peer+"  ·  "+policy:"Tailscale   ·   手动配对");
            show(pause,v.active||v.renewing||v.paired&&(!v.expired||v.paused)&&!v.fault);
            pause.setText(v.active||v.renewing?"取消":v.paused?"继续":"暂停");
            show(renew,v.paired&&!v.longTerm&&!v.paused&&!v.renewing&&!v.fault);
            show(daily,v.longTerm&&!v.paused&&!v.expired&&!v.fault);
            memoryRoom="";
            if(v.longTerm&&drive!=null&&!v.fault){
                DmStore s=engine.phoneStore();
                synchronized(s){if(s.lasting()&&!s.broken())memoryRoom=s.current().id;}
            }
            show(memory,!memoryRoom.isEmpty());
            String auth=v.asked?"已授权至 "+date(((Number)v.summary.get("untilMs")).longValue(),"MM/dd HH:mm")+" · "+v.dailyLabel:
                drive==null?"手机问答入口不可用":"管理手机问答 · "+v.dailyLabel;
            daily.setText(auth);show(revoke,!v.active);show(entry,!v.paired&&!v.active&&!v.fault);show(approval,v.active);
            shown=v.digits;sas.setText(shown.isEmpty()?"等待电脑响应…":Route.digits(shown));show(yes,!shown.isEmpty()&&!v.confirmed);
            show(conversation,v.paired);sendImage.setEnabled(engine.photos());send.setEnabled(v.canSend);send.setAlpha(v.canSend?1f:.45f);
            if(revision.accepts(v.ack))draft.setText("");
            if(!v.paired){
                if(!lastID.isEmpty()||through!=-1){draft.setText("");bubbles.removeAllViews();through=-1;lastID="";}
                return;
            }
            show(empty,v.messages.isEmpty());String id=v.messages.isEmpty()?"":str(v.messages.get(v.messages.size()-1),"clientMessageId");
            if(id.equals(lastID)&&v.through==through)return;
            boolean follow=lastID.isEmpty()||!scroll.canScrollVertically(1);
            lastID=id;through=v.through;bubbles.removeAllViews();
            for(Map<String,Object> row:v.messages){
                boolean mine="phone".equals(row.get("from"));
                LinearLayout holder=line(true);holder.setGravity(mine?Gravity.RIGHT:Gravity.LEFT);
                boolean result="final".equals(row.get("kind"));
                boolean argon=result&&DailyDrive.ARGON.equals(row.get("source"));
                String who=argon?"Go 服务自报 Argon · 请求 LOW":result?"内置引擎 · "+str(row,"source"):mine?(Picture.item(row)?"手机图片":"手机手输"):"电脑";
                String footer=(mine?(num(row,"seq")<=v.through?" · 电脑已收":" · 待电脑查收"):"");
                add(holder,label(who+"   "+date(num(row,"at"),"HH:mm")+footer,12,MUTED,false),-2,-2,0,0);
                if(Picture.item(row)){thumbnail(holder,row);add(bubbles,holder,12);continue;}
                String body=result&&!argon&&!DailyDrive.SOURCE.equals(row.get("source"))?"旧答文仅保留原档。":str(row,"text");
                TextView b=label(body,16,DARK,false);b.setBackground(bg(mine?TINT:WHITE,14));
                b.setMaxWidth(Math.max(dp(170),(int)(getResources().getDisplayMetrics().widthPixels*.75)));
                b.setPadding(dp(14),dp(10),dp(14),dp(10));add(holder,b,-2,-2,0,4);
                add(bubbles,holder,12);
            }
            if(follow)scroll.post(()->scroll.fullScroll(View.FOCUS_DOWN));
        }catch(Exception e){status.setText("无法读取本机状态，请暂停后重开");send.setEnabled(false);}
    }
    private final Runnable tick=new Runnable(){
        public void run(){if(visible){refresh();ui.postDelayed(this,350);}}
    };
    @Override protected void onStart(){super.onStart();lastID="";visible=true;startedService=false;if(engine!=null)engine.foreground(true);ui.post(tick);}
    @Override protected void onResume(){
        super.onResume();resumed=true;memoryDebounceUntil=0;
        if(reviewing&&drive!=null){reviewing=false;drive.review(false);}
    }
    @Override protected void onPause(){resumed=false;if(engine!=null)engine.creativeClose();creativeReview.dismiss();super.onPause();}
    @Override protected void onStop(){
        visible=false;ui.removeCallbacks(tick);if(engine!=null)engine.foreground(false);super.onStop();
    }
private static final int PHOTO=7204;
    private String picking="";
    private Button sendImage;
    private void pick(){
        try{
            require(here()&&hasWindowFocus()&&engine.photos()&&picking.isEmpty());
            picking=engine.phoneStore().current().id;
            Intent intent=new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
            startActivityForResult(intent,PHOTO);
        }catch(Exception e){picking="";note("请确认两端支持图片并已连接");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=PHOTO)return;
        String original=picking;picking="";
        if(result!=RESULT_OK||data==null||data.getData()==null||original.isEmpty())return;
        android.net.Uri uri=data.getData();
        if(!"content".equals(uri.getScheme())){note("请选择本地图片");return;}
        new Thread(()->{
            try{
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                try(InputStream source=getContentResolver().openInputStream(uri)){
                    byte[] part=new byte[8192];int read;
                    while((read=source.read(part))!=-1){require(bytes.size()+read<=8388608);bytes.write(part,0,read);}
                }
                byte[] raw=bytes.toByteArray();
                BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                BitmapFactory.decodeByteArray(raw,0,raw.length,o);
                require(o.outWidth>0&&o.outHeight>0&&(long)o.outWidth*o.outHeight<=24000000L);
                o.inJustDecodeBounds=false;o.inSampleSize=1;
                while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1440)o.inSampleSize*=2;
                Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length,o);require(b!=null);
                int w=b.getWidth(),h=b.getHeight();
                double scale=Math.min(1.0,880.0/Math.max(w,h));
                String chosen=null;
                for(int pass=0;pass<4&&chosen==null;pass++){
                    Bitmap image=Bitmap.createBitmap(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),Bitmap.Config.ARGB_8888);
                    Canvas c=new Canvas(image);c.drawColor(Color.WHITE);
                    c.drawBitmap(b,null,new Rect(0,0,image.getWidth(),image.getHeight()),new Paint(Paint.FILTER_BITMAP_FLAG));
                    bytes.reset();boolean compressed=image.compress(Bitmap.CompressFormat.JPEG,80,bytes);image.recycle();
                    require(compressed);
                    if(bytes.size()<=Picture.LIMIT)chosen=Picture.compact(bytes.toByteArray());
                    scale*=.72;
                }
                b.recycle();require(chosen!=null);String packed=chosen;
                byte[] jpeg=Picture.decode(packed);
                ui.post(()->{
                    if(!here()||!original.equals(pairedRoom()))return;
                    ImageView preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setMaxHeight(dp(320));
                    preview.setImageBitmap(BitmapFactory.decodeByteArray(jpeg,0,jpeg.length));
                    new AlertDialog.Builder(this).setTitle("仅手动发给电脑，不提问").setView(preview)
                    .setNegativeButton("取消",null).setPositiveButton("发送图片",(dlg,which)->{
                        try{require(here());engine.sendPhonePhoto(original,packed);refresh();}
                        catch(Exception ex){note("未确认传送，请先核对这条记录");}
                    }).show();
                });
            }catch(Exception fail){ui.post(()->{if(here())note("未发送，请改用较小的本地图片");});}
        },"prepare-photo").start();
    }
    private String pairedRoom(){
        try{return engine.phoneStore().current().id;}catch(Exception e){return "";}
    }
    private void thumbnail(LinearLayout holder,Map<String,Object> row)throws Exception{
        String id=str(row,"clientMessageId"),room=pairedRoom();
        ImageView preview=new ImageView(this);preview.setAdjustViewBounds(true);preview.setMaxWidth(dp(210));preview.setMaxHeight(dp(176));
        add(holder,preview,-2,-2,0,4);
        TextView message=label("图片读取中…",13,MUTED,false);add(holder,message,-2,-2,0,4);
        imageReads.execute(()->{
            if(!visible||!room.equals(pairedRoom()))return;
            try{
                DmStore current=engine.phoneStore();
                byte[] raw=Picture.decode(current.picture(id));
                BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=3;
                Bitmap thumb=BitmapFactory.decodeByteArray(raw,0,raw.length,options);require(thumb!=null);
                ui.post(()->{
                    if(!here()||!room.equals(pairedRoom())||!holder.isAttachedToWindow()){thumb.recycle();return;}
                    show(message,false);preview.setImageBitmap(thumb);
                    preview.setOnClickListener(v->{
                        if(!here()||!room.equals(pairedRoom()))return;
                        ImageView full=new ImageView(this);full.setAdjustViewBounds(true);
                        full.setImageBitmap(BitmapFactory.decodeByteArray(raw,0,raw.length));
                        new AlertDialog.Builder(this).setView(full).setPositiveButton("关闭",null).show();
                    });
                });
            }catch(Exception failure){ui.post(()->message.setText("图片暂时无法读取"));}
        });
    }
    private static final java.util.concurrent.ExecutorService imageReads=java.util.concurrent.Executors.newSingleThreadExecutor();
}
