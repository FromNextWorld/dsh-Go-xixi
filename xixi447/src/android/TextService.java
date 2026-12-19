package io.xixi.go447;

import android.app.*;
import android.content.*;
import android.os.*;

/** A visible, explicitly enabled foreground service. No boot receiver, wake lock or restart loop. */
public final class TextService extends Service {
    private static final String CHANNEL="xixi-go447-direct";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Engine engine;
    private final Runnable watch=new Runnable(){
        public void run(){
            try{if(engine!=null&&engine.view().background){handler.postDelayed(this,1500);return;}}
            catch(Exception ignored){}
            stopSelf();
        }
    };
    public IBinder onBind(Intent ignored){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        engine=MainActivity.instance();
        try{
            if(engine==null||intent==null){stopSelf();return START_NOT_STICKY;}
            if("pause".equals(intent.getAction())){
                engine.pause(true);stopSelf();return START_NOT_STICKY;
            }
            if(!engine.view().background){stopSelf();return START_NOT_STICKY;}
            NotificationManager mgr=getSystemService(NotificationManager.class);
            mgr.createNotificationChannel(new NotificationChannel(CHANNEL,"希希离页收发",NotificationManager.IMPORTANCE_LOW));
            if(!mgr.areNotificationsEnabled()||mgr.getNotificationChannel(CHANNEL).getImportance()==NotificationManager.IMPORTANCE_NONE)
                throw new IllegalStateException();
            int opts=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent show=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),opts);
            PendingIntent pause=PendingIntent.getService(this,1,new Intent(this,TextService.class).setAction("pause"),opts);
            Notification msg=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(getApplicationInfo().icon).setContentTitle("希希随行 · 离页收发")
                .setContentText("仅限已配对电脑。点此查看连接和问答授权。")
                .setCategory(Notification.CATEGORY_SERVICE).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(show)
                .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"暂停收发",pause).build()).build();
            startForeground(447,msg);engine.service(true);handler.removeCallbacks(watch);handler.post(watch);
        }catch(Exception failure){MainActivity.serviceError=true;stopSelf();}
        return START_NOT_STICKY;
    }
    @Override public void onDestroy(){
        handler.removeCallbacks(watch);if(engine!=null)engine.service(false);
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
