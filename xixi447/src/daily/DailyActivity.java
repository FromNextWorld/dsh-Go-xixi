package io.xixi.go447.local;

import android.app.*;
import android.os.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** Non-exported. Receives no message and has no send action. */
public final class DailyActivity extends Activity {
    private static final int INK=0xff122d39,SEA=0xff006862,PAPER=0xfff4f8f7,RED=0xff913827;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private DailyAndroid.Review review;
    private DailyInbox box;
    private LinearLayout panel;
    private TextView label,detail,digits;
    private Button start,pause,revoke;
    private CheckBox model,basis,balance,content;
    private EditText secret;
    private Button choose;
    private void clearChoice(){
        if(secret!=null){secret.getText().clear();basis.setChecked(false);balance.setChecked(false);content.setChecked(false);}
    }
    private CheckBox approval(String label){
        CheckBox c=new CheckBox(this);c.setSaveEnabled(false);c.setFilterTouchesWhenObscured(true);
        c.setText(label);panel.addView(c);c.setOnCheckedChangeListener((v,x)->{if(choose!=null)render();});return c;
    }
    private String shown="",notice="";
    private boolean visible;
    private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
    private TextView line(String text,int size,boolean bold){
        TextView t=new TextView(this);t.setText(text);t.setTextColor(INK);t.setTextSize(size);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSaveEnabled(false);t.setLineSpacing(dp(3),1);t.setPadding(0,dp(6),0,dp(6));
        panel.addView(t,new LinearLayout.LayoutParams(-1,-2));return t;
    }
    private Button button(String caption,int tint,Runnable action){
        Button b=new Button(this);b.setText(caption);b.setTextSize(16);b.setTextColor(0xffffffff);
        GradientDrawable bg=new GradientDrawable();bg.setCornerRadius(dp(13));bg.setColor(tint);b.setBackground(bg);
        b.setSaveEnabled(false);b.setFilterTouchesWhenObscured(true);b.setMinHeight(dp(50));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(9);panel.addView(b,p);
        b.setOnClickListener(v->{
            if(!visible||!hasWindowFocus()||!b.isEnabled()||getSystemService(KeyguardManager.class).isDeviceLocked())return;
            b.setEnabled(false);notice="";action.run();render();
        });
        return b;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if((e.getFlags()&3)!=0){
            MotionEvent cancel=MotionEvent.obtain(e);cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);cancel.recycle();return true;
        }
        return super.dispatchTouchEvent(e);
    }
    private static String time(long t){return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.CHINA).format(new Date(t));}
    private static String brief(String id){return id==null||id.length()<6?"未建立":id.substring(0,6);}
    private void render(){
        if(review==null||box==null||!visible)return;
        ui.removeCallbacks(tick);
        Map<String,Object> s=box.status(review.sid);DailyLink l=box.connection(review.sid);
        String phase=(String)s.get("phase"),issue=(String)s.get("issue");
        boolean active=Boolean.TRUE.equals(s.get("enabled")),valid=review.current();
        long until=((Number)s.get("untilMs")).longValue();
        boolean argon=l!=null?l.argon:Boolean.TRUE.equals(s.get("argon"));
        boolean resume=until>System.currentTimeMillis()&&!Boolean.TRUE.equals(s.get("revoked"));
        String grant=l!=null?l.grant:resume?(String)s.get("grantId"):"";
        String pending=(String)s.get("pendingId");shown="";
        String error=DailyAndroid.problem();
        String hint=active?"日常已连接":l!=null?("ROTATING".equals(phase)?"正在安全换链":shown.isEmpty()?"正在核对本机引擎":"请再次核对授权"):
            "REVOKED".equals(phase)?"此授权已撤销":"EXPIRED".equals(phase)?"此授权已到期":resume?"日常已暂停":"日常未启用";
        label.setText(hint+(l==null&&!resume?"":argon?" · Go Argon LOW":" · DeepSeek"));
        boolean held=Boolean.TRUE.equals(s.get("priorBlocked"));
        String reason=held?"旧授权还有未决题，已保留原号并停用新授权。请先核清旧题。":notice;
        if(reason.isEmpty()&&l==null&&!review.validPair())reason="配对、最新记录或核准时间已变化，请返回原会话重新打开。";
        if(reason.isEmpty()&&l==null&&!error.isEmpty())reason=error;
        if(reason.isEmpty())switch(issue){
            case "memory_error":case "memory_off":reason="记忆未就绪，问答已暂停。请回随行主页点「记忆接续」核验，或选择手动传字。";break;
            case "storage":reason="本机记录核验失败，已禁止发送。";break;
            case "restart":reason="应用已重开，已保存的回答可按原号读取。";break;
            case "listener":reason="内置引擎未就绪，请核对本次登录状态。";break;
            case "approval_failed":case "rotation_failed":case "disconnected":reason="连接未完成或已中断。请核对账号、授权与原配对后手动重连。";break;
            case "invalid_response":case "failed":case "unavailable":reason="未取得完整可信答复。请核对本机模式和官方账号可用性。";break;
            default:break;
        }
        long limit=l!=null?l.until:resume?until:review.limit;
        detail.setText("配对 "+brief(review.sid)+"    授权 "+brief(grant)+(limit>0?"\n截止 "+time(limit):"")+
            (l==null?"\n只接收第 "+review.after+" 条记录之后的新提问":"\n授权起点之后的新提问可交手机处理")+
            (pending.isEmpty()?"":Boolean.TRUE.equals(s.get("interrupted"))?"\n旧进程已中断，原号不会重发。核清后可撤销此授权。":"\n一条提问处理中")+
            (reason.isEmpty()?"":"\n"+reason));
        digits.setText(shown);digits.setVisibility(shown.isEmpty()?View.GONE:View.VISIBLE);
        start.setVisibility(l==null?View.VISIBLE:View.GONE);
        start.setText(resume&&!argon?"确认恢复 DeepSeek 原授权":"本人选用 DeepSeek 和检索记忆");
        boolean free=l==null&&!held&&pending.isEmpty()&&review.validPair()&&!"storage".equals(issue);
        for(View v:new View[]{basis,balance,content,secret})v.setEnabled(free&&!model.isChecked());
        choose.setEnabled(free&&!model.isChecked()&&basis.isChecked()&&balance.isChecked()&&content.isChecked()&&secret.length()>=16);
        if(!free)clearChoice();
        model.setEnabled(l==null);
        boolean allowed=free&&model.isChecked()&&valid&&error.isEmpty()&&!"storage".equals(issue);
        start.setEnabled(allowed&&l==null&&pending.isEmpty());start.setAlpha(allowed?1f:.5f);
        
        pause.setVisibility(l==null?View.GONE:View.VISIBLE);pause.setEnabled(l!=null);
        revoke.setVisibility(l!=null||resume?View.VISIBLE:View.GONE);revoke.setEnabled(l!=null||resume);
        ui.postDelayed(tick,550);
    }
    private final Runnable tick=this::render;
    @Override public void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setStatusBarColor(INK);getWindow().setNavigationBarColor(PAPER);
        review=DailyAndroid.take(getIntent().getStringExtra(DailyAndroid.REF));
        if(review==null){finish();return;}
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(PAPER);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20),dp(20),dp(20),dp(28));scroll.addView(panel);setContentView(scroll);
        line("希希的日常对话",24,true);label=line("",18,true);label.setTextColor(SEA);
        detail=line("",15,false);digits=line("",29,true);digits.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        try{box=DailyAndroid.open(this);}catch(RuntimeException fail){label.setText("本机加密记录不可用，未启用日常。");return;}
        model=new CheckBox(this);model.setChecked(false);model.setSaveEnabled(false);model.setFilterTouchesWhenObscured(true);
        model.setText("仅批准文字与检索记忆交给 "+Target211.CHOICE+"，不批准图片或自动换模型");panel.addView(model);
        model.setOnCheckedChangeListener((v,checked)->{if(checked)clearChoice();render();});
        start=button("",SEA,()->{
            try{if(!model.isChecked())return;model.setChecked(false);review.start(Target211.CHOICE);}catch(Exception denied){notice="未能启用。请回随行主页点「记忆接续」确认已开启，再核对原配对。也可手动传字。";}
        });
        pause=button("停用并取消在途",INK,()->box.pause(review.sid));
        revoke=button("结束原号并撤销日常授权",RED,()->{
            box.revoke(review.sid);notice="本机已停止。再次启用需重新授权。";
        });
        line("可选 · OpenCode Go / Gemini 4 Argon",17,true);
        line("仅供本人选择的新文字会话，最长十分钟。未确认日常陪聊适用时请保留 DeepSeek。仅核服务自报型号和发出的 LOW，无法证明实际后端。",15,false);
        basis=approval("我已确认该专用凭据适用于本应用的日常陪聊");
        balance=approval("我已核实 Go 额度可用且 Use balance 关闭，服务计费设置无法由此页代查");
        content=approval("仅同意本配对的新问题、固定希希身份和本次授权内最近至多四轮及纠正交给 Go，不含迁入材料、旧私聊或画面");
        secret=new EditText(this);secret.setSingleLine(true);secret.setHint("仅本次使用的 OpenCode Go 专用密钥");
        secret.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        secret.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        secret.setSaveEnabled(false);secret.setFilterTouchesWhenObscured(true);
        secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        secret.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4097)});panel.addView(secret);
        choose=button("本人选用 Argon LOW，开始新授权",SEA,()->{
            try{
                if(model.isChecked())return;
                review.startArgon(secret.getText().toString(),basis.isChecked(),balance.isChecked(),content.isChecked());
            }catch(Exception denied){notice="Go 未启用。请核对专用密钥、授权、配对与记忆状态。没有改投其他模型。";}
            finally{clearChoice();}
        });
        line("切换前先停用，处理未决原号后回主页重进。Go 停用、撤销或进程结束即失效。已交服务的内容无法撤回。",15,false);
        line("DeepSeek 授权范围",17,true);
        line("仅此配对。你主动发给希希的新问题、同一授权最近至多四轮问答，以及手机从身份关系、迁入资料和此配对历次 DeepSeek 成功问答中选出的记忆片段，将经本应用内置引擎 交给同一 DeepSeek 官方账号模型。可能消耗额度。手动传字、图片和原单题不参与。",15,false);
        line("答文留在本机并可回到原配对。仅当前登录期内有效，恢复不延长。离开页面继续，重开应用需本人恢复。停用或撤销不删除已存记录。",15,false);
        line("连接方法",17,true);
        line("先用本包账号页登录，再点记忆接续核准新资料。本次只允许当前电脑的新提问，旧题不补投。",15,false);
        line("deepseek-account / deepseek-flash\n来源依据为内置引擎回执，未取得系统或供应商独立回证。",14,false);
    }
    @Override public void onResume(){super.onResume();visible=true;render();}
    @Override public void onPause(){visible=false;clearChoice();if(model!=null)model.setChecked(false);ui.removeCallbacks(tick);super.onPause();}
}
