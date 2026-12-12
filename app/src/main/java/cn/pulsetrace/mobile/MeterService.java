package cn.pulsetrace.mobile;

import android.app.*;
import android.content.*;
import android.os.*;

public final class MeterService extends Service {
    private static final String CHANNEL="live_v1", STOP="cn.pulsetrace.mobile.STOP";
    static volatile Trace current;
    static volatile Trace.Target choice=Trace.DEVICE;
    private Trace trace;
    private HandlerThread thread;
    private Handler worker;
    private final Handler main=new Handler(Looper.getMainLooper());
    private Sources source;
    // Android throttles session polls; too-frequent queries can keep serving stale values.
    // Leave a full interval after the second (mobile) summary, including across restarts.
    private static volatile long nextAppRead;
    private Trace.Reading pollApp(long wall) {
        try {return source.selected(wall);}
        finally {nextAppRead=SystemClock.elapsedRealtime()+Trace.PERIOD;}
    }
    private boolean statsUnavailable,eventsUnavailable;
    private volatile boolean closing;
    static void channel(Context c) {
        NotificationManager m=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=new NotificationChannel(CHANNEL,"流量监控",NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("显示正在进行的统计，并可随时停止。");
        ch.setShowBadge(false);
        m.createNotificationChannel(ch);
    }
    static boolean visible(Context c) {
        NotificationManager m=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=m.getNotificationChannel(CHANNEL);
        return m.areNotificationsEnabled() && ch!=null && ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    static Intent stopIntent(Context c,Trace t) {
        return new Intent(c,MeterService.class).setAction(STOP).putExtra("run",t.origin);
    }
    private Notification notification() {
        int flags=PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),flags);
        PendingIntent stop=PendingIntent.getService(this,2,stopIntent(this,trace),flags);
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
                .setSmallIcon(R.drawable.ic_meter).setContentTitle(trace.target.app()?
                        "流迹 · 单应用追踪中":"流迹 · 整机统计中")
                .setContentText("点此查看统计，或点击停止结束本次记录")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setWhen(trace.epoch).setUsesChronometer(true)
                .addAction(new Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(this,android.R.drawable.ic_media_pause),
                    "停止",stop).build());
        if(Build.VERSION.SDK_INT>=31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id) {
        if(i!=null && STOP.equals(i.getAction())) {
            if(trace==null) stopSelf();
            else if(trace.origin==i.getLongExtra("run",-1)) stopGracefully();
            return START_NOT_STICKY;
        }
        if(trace!=null) return START_NOT_STICKY;
        trace=current;
        if(trace==null || !trace.active()) {stopSelf();return START_NOT_STICKY;}
        try {
            channel(this);
            startForeground(33,notification());
            thread=new HandlerThread("pulse-counters",android.os.Process.THREAD_PRIORITY_BACKGROUND);
            thread.start(); worker=new Handler(thread.getLooper());
            source=new Sources(this,trace);
            worker.post(this::tick);
        } catch(RuntimeException ex) {
            close("启动失败，请检查通知与前台服务权限");
        }
        return START_NOT_STICKY;
    }
    private long elapsed(){return SystemClock.elapsedRealtime()-trace.origin;}
    private String blocking() {
        if(!visible(this)) return "通知已关闭，统计停止";
        if(trace.target.app()) {
            if(!Sources.access(this)) return "使用情况访问权限已关闭";
            if(!Sources.valid(this,trace.target)) return "应用已移除或标识已变更";
            if(Math.abs(System.currentTimeMillis()-trace.epoch-elapsed())>5000)
                return "系统时间已变更，请重新开始";
        }
        return null;
    }
    private void tick() {
        if(closing || trace.ending() || !trace.active()) return;
        boolean app=trace.target.app();
        try {
            String why=blocking();
            if(why!=null){close(why);return;}
            long now=System.currentTimeMillis();
            if(app) {
                try {eventsUnavailable=!source.readEvents(now);}
                catch(SecurityException e){throw e;}
                catch(RuntimeException e){eventsUnavailable=true;}
            }
            if(!trace.target.shared && (!app || SystemClock.elapsedRealtime()>=nextAppRead)) {
                long sampleTime=elapsed();
                try {
                    Trace.Reading r=app?pollApp(now):Sources.device();
                    if(!trace.ending() && !closing) trace.sample(sampleTime,r);
                    statsUnavailable=r.v[Trace.RX]<0 || r.v[Trace.TX]<0;
                } catch(SecurityException e){throw e;}
                catch(RuntimeException e){statsUnavailable=true;}
            }
            trace.warn(elapsed(),statsUnavailable?"系统流量统计暂不可用，正在重试":
                    eventsUnavailable?"系统活动事件暂不可用，正在重试":"");
        } catch(SecurityException e) {close("系统拒绝了统计访问"); return;}
        catch(RuntimeException e) {close("系统统计服务异常，请重新开启");return;}
        if(!closing && !trace.ending()) worker.postDelayed(this::tick,1000);
    }
    private void stopGracefully() {
        if(closing || trace.ending() || !trace.active()) return;
        trace.requestEnd();
        long stopTime=elapsed(), wall=System.currentTimeMillis();
        worker.removeCallbacksAndMessages(null);
        worker.post(()->{
            if(closing) return;
            try {
                if(blocking()==null) {
                    if(trace.target.app()) source.readEvents(wall);
                    if(!trace.target.app()) trace.sample(stopTime,Sources.device());
                    else if(!trace.target.shared && trace.origin+stopTime>=nextAppRead)
                        trace.sample(stopTime,pollApp(wall));
                    else if(!trace.target.shared) trace.system(stopTime,"未满一个轮询周期，流量截至最近采样");

                }
            } catch(RuntimeException e) { trace.system(stopTime,"末次读取失败，保留上次结果"); }
            closeAt(stopTime,"已停止监控");
        });
        main.postDelayed(()->{
            if(!closing && trace.active()) closeAt(stopTime,"已停止 · 末次统计超时");
        },3500);
    }
    private void close(String why) {closeAt(elapsed(),why);}
    private void closeAt(long time,String why) {
        if(closing) return;
        closing=true;
        main.post(()->{
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            trace.finish(time,why);
        });
    }
    @Override public void onDestroy() {
        closing=true;
        main.removeCallbacksAndMessages(null);
        if(worker!=null) worker.removeCallbacksAndMessages(null);
        if(thread!=null) thread.quit();
        if(trace!=null) trace.finish(elapsed(),"服务已结束");
        super.onDestroy();
    }
}
