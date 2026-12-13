package cn.pulsetrace.mobile;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Toast;

import java.io.*;
import java.nio.charset.StandardCharsets;
import static cn.pulsetrace.mobile.MeterService.*;

public final class MainActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private Console ui;
    boolean masked;
    private boolean resumed,wasLive,starting;
    private static final int PERMISSION=47,EXPORT=48;
    private final Runnable beat=new Runnable() {
        public void run() {
            if(!resumed) return;
            boolean live=current!=null && current.active();
            if(live || wasLive) ui.render();
            wasLive=live;
            if(live) main.postDelayed(this,800);
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        channel(this);
        masked=getPreferences(MODE_PRIVATE).getBoolean("privacy",false);
        setPrivacy();
        ui=new Console(this);
        if(state!=null){ui.filter=state.getInt("logFilter",0);ui.page(state.getInt("page",0));}
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page",ui.tab);out.putInt("logFilter",ui.filter);
    }
    @Override protected void onResume() {
        super.onResume(); resumed=true;
        refresh();
    }
    void refresh(){
        main.removeCallbacks(beat);
        ui.render();
        wasLive=current!=null && current.active();
        if(resumed && wasLive)main.postDelayed(beat,500);
    }
    @Override protected void onPause() {
        resumed=false;main.removeCallbacks(beat);super.onPause();
    }
    void toast(String s) {Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
    private void setPrivacy() {
        int flag=WindowManager.LayoutParams.FLAG_SECURE;
        if(masked) getWindow().addFlags(flag); else getWindow().clearFlags(flag);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(!masked);
    }
    void privacy() {
        masked=!masked;
        getPreferences(MODE_PRIVATE).edit().putBoolean("privacy",masked).apply();
        setPrivacy();ui.render();
        toast(masked?"已隐藏目标名称并限制当前窗口截图":"隐私遮罩已关闭");
    }
    void help() {
        new AlertDialog.Builder(this).setTitle("流迹 · 使用说明").setMessage(
            "1   点「筛选应用」，按名称或包名选择一个应用；也可以直接看整机流量。\n\n"+
            "2   点「开启监控」。单应用模式需在系统中允许「使用情况访问权限」。回到这里后再次点开启，等基线就绪，再切换到目标应用操作。\n\n"+
            "3   回到流迹或从通知栏停止。日志可按类型筛选，停止后可导出 CSV。记录仅在内存中保留，清空、开始新会话或进程退出后丢失。\n\n"+
            "可见范围   整机约每秒一次；单应用约每 16 秒查询一次 Wi-Fi 和移动网络统计。系统可能合并或延迟入账，并非逐请求追踪。活动只含系统报告的页面状态、前台服务、待机分组、快捷方式和交互标记，不含输入内容、界面文本、地址或报文。\n\n"+
            "联调   首页点「SO 活动」查看原生热点，或直接点「应用联调」分析调试报告。\n\n" +
            "隐私   点右上角的眼睛图标切换遮罩，隐藏已选目标并限制本窗口截图。通知一直显示监控状态。CSV 不含应用名、包名、UID 或绝对日期。")
            .setPositiveButton("知道了",null).show();
    }
    void select() {
        if(current!=null && current.active()){toast("停止后可切换目标");return;}
        new TargetPicker(this).open();
    }
    void picked(Trace.Target t) {
        if(current!=null && current.active())return;
        if(choice.pkg.equals(t.pkg) && choice.uid==t.uid && choice.shared==t.shared)return;
        discard("切换监控范围？",()->{
            current=null;choice=t;ui.reset();refresh();
        });
    }
    void clear() {
        if(current==null || current.active())return;
        discard("清空本次记录？",()->{current=null;ui.reset();refresh();});
    }
    private void discard(String title,Runnable proceed) {
        if(current==null){proceed.run();return;}
        new AlertDialog.Builder(this).setTitle(title)
            .setMessage("当前记录只存在内存中。继续会清空这次记录，需要保留时请先导出 CSV。")
            .setNegativeButton("取消",null).setPositiveButton("继续",(d,w)->proceed.run()).show();
    }
    void action() {
        if(starting)return;
        if(current!=null && current.active()) {
            if(!current.ending()) {
                try{ startService(stopIntent(this,current)); }
                catch(RuntimeException e){stopService(new Intent(this,MeterService.class));}
            }
            refresh();return;
        }
        if(!visible(this)) {
            if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    !=PackageManager.PERMISSION_GRANTED && !getPreferences(MODE_PRIVATE).getBoolean("asked",false)) {
                getPreferences(MODE_PRIVATE).edit().putBoolean("asked",true).apply();
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},PERMISSION);
            } else notifications();
            return;
        }
        if(choice.app() && !Sources.access(this)) {
            new AlertDialog.Builder(this).setTitle("允许查看使用情况")
                .setMessage("Android 用这个权限提供分应用流量和活动事件。流迹只保留选中的应用，不记录输入或页面内容。请在系统中启用「流迹」，返回后点开启。")
                .setNegativeButton("取消",null).setPositiveButton("去设置",(d,w)->{
                    try {startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS,Uri.parse("package:"+getPackageName())));}
                    catch(ActivityNotFoundException e){openSettings(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));}
                }).show();
            return;
        }
        if(!Sources.valid(this,choice)) {toast("应用信息有变，请重新筛选");return;}
        discard("开始新会话？",this::begin);
    }
    private void begin() {
        if(starting || (current!=null && current.active()))return;
        starting=true;
        Trace before=current;
        try {
            current=new Trace(choice,System.currentTimeMillis(),SystemClock.elapsedRealtime());
            startForegroundService(new Intent(this,MeterService.class));
            ui.reset();refresh();
        } catch(RuntimeException ex) {
            current=before;refresh();toast("服务启动失败，请检查系统权限后重试");
        } finally {starting=false;}
    }
    private void openSettings(Intent i) {
        try{startActivity(i);}
        catch(ActivityNotFoundException e){toast("请从系统设置手动打开此权限");}
    }
    private void notifications() {
        new AlertDialog.Builder(this).setTitle("需要可见的监控通知")
            .setMessage("通知会显示正在监控并提供停止按钮。请允许流迹发送通知，并开启「流量监控」通知类别。")
            .setPositiveButton("去设置",(d,w)->openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName())))
            .setNegativeButton("取消",null).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if(code==PERMISSION) {
            if(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED) action();
            else toast("通知未开启，尚未开始监控");
        }
    }
    void export() {
        if(current==null||current.active()){toast("请先停止监控");return;}
        Intent make=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv").putExtra(Intent.EXTRA_TITLE,"PulseTrace.csv");
        try {startActivityForResult(make,EXPORT);}
        catch(ActivityNotFoundException ex){toast("系统文件选择器不可用");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(code!=EXPORT || result!=RESULT_OK || data==null || data.getData()==null) return;
        final Trace saved=current;
        if(saved==null || saved.active()){toast("记录已过期，请重新采集");return;}
        final Uri uri=data.getData();
        new Thread(()->{
            try {
                OutputStream stream=getContentResolver().openOutputStream(uri,"wt");
                if(stream==null) throw new IOException("missing file");
                try(Writer w=new BufferedWriter(new OutputStreamWriter(stream,StandardCharsets.UTF_8))) {
                    saved.writeCsv(w);
                }
                main.post(()->toast("已导出脱敏 CSV"));
            } catch(IOException|RuntimeException e) {
                main.post(()->toast("写入失败，请检查保存位置"));
            }
        },"pulse-export").start();
    }
}
