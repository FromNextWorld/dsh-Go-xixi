package io.xixi.go447.local;
import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** No import, clipboard, login Intent extras, credential display or persistence. */
public final class AccountActivity extends Activity {
    private LinearLayout panel;
    private TextView status;
    private PlatformLogin attempt;
    private String pending;
    private long received;
    private Button login,confirm,stop;
    private boolean here(){return !isDestroyed()&&!isFinishing()&&hasWindowFocus()&&!getSystemService(KeyguardManager.class).isDeviceLocked();}
    private TextView line(String text,int size){
        TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(0xff173834);
        v.setPadding(6,18,6,18);v.setSaveEnabled(false);panel.addView(v);return v;
    }
    private Button button(String text,Runnable action){
        Button v=new Button(this);v.setText(text);v.setFilterTouchesWhenObscured(true);v.setSaveEnabled(false);
        v.setOnClickListener(ignored->{if(here())action.run();});panel.addView(v);return v;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){if((e.getFlags()&3)!=0){clear();return true;}return super.dispatchTouchEvent(e);}
    private void clear(){
        if(attempt!=null)attempt.close();attempt=null;pending=null;
        if(confirm!=null){confirm.setEnabled(false);login.setEnabled(Account.current()==null);}
    }
    private void begin(){
        if(attempt!=null||Account.current()!=null)return;
        login.setEnabled(false);status.setText("请在官方页面核对账号，授权后返回此处。");
        final PlatformLogin job=attempt=new PlatformLogin();
        ScreenGate.async(()->{
            try{
                String ticket=job.request(url->runOnUiThread(()->{
                    try{
                        if(attempt!=job||!here()){clear();return;}
                        startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
                    }catch(Exception denied){clear();status.setText("无法打开官方登录页，未启用账号。");}
                }));
                runOnUiThread(()->{
                    if(attempt!=job||isDestroyed()||isFinishing())return;
                    pending=ticket;received=SystemClock.elapsedRealtime();
                    status.setText("已收到本次官方授权。请核对浏览器中授权的账号，确认后才可用于本应用。");
                    confirm.setEnabled(true);
                    confirm.postDelayed(()->{if(attempt==job){clear();status.setText("待确认授权已过期。");}},120000);
                });
            }catch(Exception denied){runOnUiThread(()->{if(attempt==job){clear();status.setText("本次登录未完成，未开通任何问答。");}});}
        });
    }
    private void accept(){
        try{
            if(pending==null||SystemClock.elapsedRealtime()-received>=120000)throw new IOException();
            DailyAndroid.open(this).logout();
            Account.login(pending,DailyInbox.MAX);status.setText("本次账号已启用。请回主页单独核准文字或看屏。");
        }catch(Exception denied){status.setText("授权未生效，请重新登录。");}
        finally{clear();}
    }
    private void end(){
        Account.clear();clear();
        try{DailyAndroid.open(this).logout();}catch(Exception ignored){}
        status.setText("本机已退出，已关闭私有引擎。远端授权请在官方账号处管理。");
    }
    @Override protected void onCreate(Bundle b){
        super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView sc=new ScrollView(this);sc.setBackgroundColor(0xfff4f7f6);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(20*getResources().getDisplayMetrics().density);panel.setPadding(pad,pad,pad,pad);
        sc.addView(panel);setContentView(sc);
        line("官方账号",25).setTypeface(Typeface.DEFAULT_BOLD);
        line("通过浏览器打开 DeepSeek 官方授权页。授权仅留在本应用进程，最长七天，进程结束需重新登录。不会读取其他应用账号。",16);
        status=line(Account.current()==null?"未登录。手动收发仍可使用。":"当前账号已启用。",16);
        login=button("使用官方账号登录",this::begin);login.setEnabled(Account.current()==null);
        confirm=button("确认在本应用使用刚授权的账号",this::accept);confirm.setEnabled(false);
        stop=button("取消授权或退出本机账号",this::end);
        button("返回",this::finish);
        line("希希随行 2.1.1 · 个人定制版\n源自 ccch1mneyyy/dsh-Go v2.1.1，已修改安卓界面、运行方式与授权逻辑。受 GNU AGPL v3 约束。",14);
        button("查看许可与依赖归属",()->{
            try(BufferedReader r=new BufferedReader(new InputStreamReader(getAssets().open("licenses/NOTICE.txt"),StandardCharsets.UTF_8))){
                StringBuilder s=new StringBuilder();String l;while((l=r.readLine())!=null)s.append(l).append('\n');
                new AlertDialog.Builder(this).setTitle("许可与来源").setMessage(s.toString()).setPositiveButton("关闭",null).show();
            }catch(Exception failure){status.setText("请查看随源码交付的许可。");}
        });
    }
    @Override protected void onDestroy(){clear();super.onDestroy();}
}
