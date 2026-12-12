package cn.pulsetrace.mobile;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.net.ConnectivityManager;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Process;

import java.util.*;
import static cn.pulsetrace.mobile.Trace.*;

/** Public OS counters only. Never opens a socket, installs a VPN or requests packet contents. */
@SuppressWarnings("deprecation")
final class Sources {
    static boolean access(Context c) {
        AppOpsManager ops=c.getSystemService(AppOpsManager.class);
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static List<Target> targets(Context c) {
        PackageManager pm=c.getPackageManager();
        Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String,Target> unique=new HashMap<>();
        for(ResolveInfo info:pm.queryIntentActivities(launcher,0)) {
            String p=info.activityInfo.packageName;
            if(unique.containsKey(p) || p.equals(c.getPackageName())) continue;
            try {
                PackageInfo item=pm.getPackageInfo(p,0);
                String label=String.valueOf(item.applicationInfo.loadLabel(pm)).replaceAll("[\\r\\n\\t]"," ");
                unique.put(p,new Target(label,p,item.applicationInfo.uid,shared(pm,item)));
            } catch(PackageManager.NameNotFoundException ignored) { /* removed during listing */ }
        }
        List<Target> all=new ArrayList<>(unique.values());
        java.text.Collator order=java.text.Collator.getInstance(Locale.CHINA);
        all.sort((x,y)->order.compare(x.name,y.name));
        return all;
    }
    private static boolean shared(PackageManager pm,PackageInfo item) {
        String[] names=pm.getPackagesForUid(item.applicationInfo.uid);
        return item.sharedUserId!=null || names==null || names.length!=1 ||
                !item.packageName.equals(names[0]);
    }
    static boolean valid(Context c,Target t) {
        if(!t.app()) return true;
        try {
            PackageManager pm=c.getPackageManager();
            PackageInfo item=pm.getPackageInfo(t.pkg,0);
            return item.applicationInfo.uid==t.uid && shared(pm,item)==t.shared;
        } catch(PackageManager.NameNotFoundException e) {return false;}
    }
    static Reading device() {
        Reading r=new Reading();
        r.matched=true;
        r.pair(RX,TrafficStats.getTotalRxBytes(),TrafficStats.getTotalTxBytes());
        r.pair(RP,TrafficStats.getTotalRxPackets(),TrafficStats.getTotalTxPackets());
        r.pair(MR,TrafficStats.getMobileRxBytes(),TrafficStats.getMobileTxBytes());
        return r;
    }
    private final Trace trace;
    private final NetworkStatsManager stats;
    private final UsageStatsManager events;
    private long cursor;
    private final long from;
    Sources(Context c,Trace t) {
        trace=t; cursor=t.epoch;
        stats=c.getSystemService(NetworkStatsManager.class);
        events=c.getSystemService(UsageStatsManager.class);
        // A fixed left edge avoids counting a rolling window as network activity.
        from=(t.epoch/86400000L-1)*86400000L;
    }

    Reading selected(long now) {
        Reading r=new Reading();
        read(r,ConnectivityManager.TYPE_WIFI,now);
        read(r,ConnectivityManager.TYPE_MOBILE,now);
        return r;
    }
    private void read(Reading r,int type,long now) {
        // Read complete accounting buckets, even when the active bucket ends later today.
        // Only deltas between successive readings are emitted, never the initial history.
        try(NetworkStats results=stats.querySummary(type,null,from,now+86400000L)) {
            if(results==null) throw new IllegalStateException("no summary");
            NetworkStats.Bucket b=new NetworkStats.Bucket();
            while(results.hasNextBucket() && results.getNextBucket(b)) {
                if(b.getUid()!=trace.target.uid || b.getTag()!=NetworkStats.Bucket.TAG_NONE) continue;
                r.add(trace.target,b.getUid(),type==ConnectivityManager.TYPE_WIFI,
                    b.getState()==NetworkStats.Bucket.STATE_FOREGROUND,
                    b.getMetered()==NetworkStats.Bucket.METERED_YES,
                    b.getRxBytes(),b.getTxBytes(),b.getRxPackets(),b.getTxPackets());
            }
        } catch(android.os.RemoteException e) {
            throw new IllegalStateException("Network statistics unavailable",e);
        }
    }
    boolean readEvents(long until) {
        if(until<=cursor) return true;
        UsageEvents stream;
        if(Build.VERSION.SDK_INT>=35) {
            stream=events.queryEvents(new UsageEventsQuery.Builder(cursor,until)
                    .setPackageNames(trace.target.pkg)
                    .setEventTypes(UsageEvents.Event.ACTIVITY_RESUMED,UsageEvents.Event.ACTIVITY_PAUSED,
                        UsageEvents.Event.ACTIVITY_STOPPED,UsageEvents.Event.FOREGROUND_SERVICE_START,
                        UsageEvents.Event.FOREGROUND_SERVICE_STOP,UsageEvents.Event.USER_INTERACTION,
                        UsageEvents.Event.SHORTCUT_INVOCATION,UsageEvents.Event.STANDBY_BUCKET_CHANGED)
                    .build());
        } else stream=events.queryEvents(cursor,until);
        if(stream==null) return false;
        UsageEvents.Event e=new UsageEvents.Event();
        while(stream.hasNextEvent() && stream.getNextEvent(e)) {
            if(!trace.target.pkg.equals(e.getPackageName()) || e.getTimeStamp()<cursor ||
                    e.getTimeStamp()>=until) continue;
            String title;
            switch(e.getEventType()) {
                case UsageEvents.Event.ACTIVITY_RESUMED: title="页面进入前台"; break;
                case UsageEvents.Event.ACTIVITY_PAUSED: title="页面暂停"; break;
                case UsageEvents.Event.ACTIVITY_STOPPED: title="页面不再可见"; break;
                case UsageEvents.Event.FOREGROUND_SERVICE_START: title="前台服务启动"; break;
                case UsageEvents.Event.FOREGROUND_SERVICE_STOP: title="前台服务停止"; break;
                case UsageEvents.Event.USER_INTERACTION: title="发生用户交互"; break;
                case UsageEvents.Event.SHORTCUT_INVOCATION: title="使用应用快捷方式"; break;
                case UsageEvents.Event.STANDBY_BUCKET_CHANGED: title="应用待机分组变更"; break;
                default: continue;
            }
            trace.appEvent(e.getTimeStamp(),e.getPackageName(),title);
        }
        cursor=until;
        return true;
    }
}
