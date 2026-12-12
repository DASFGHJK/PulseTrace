package cn.pulsetrace.mobile;

import java.io.IOException;
import java.io.Writer;
import java.util.*;

/** Core is Android-free. All offsets are milliseconds from a monotonic session start. */
final class Trace {
    static final int RX=0, TX=1, RP=2, TP=3, WR=4, WT=5, MR=6, MT=7,
            FR=8, FT=9, BR=10, BT=11, CR=12, CT=13, SIZE=14;
    static final int DATA=1, ACT=2, SYS=3;
    static final int LIMIT=14400, PERIOD=16000;
    static final class Target {
        final String name, pkg;
        final int uid;
        final boolean shared;
        Target(String name, String pkg, int uid, boolean shared) {
            this.name=name; this.pkg=pkg; this.uid=uid; this.shared=shared;
        }
        boolean app(){return !pkg.isEmpty();}
    }
    static final Target DEVICE=new Target("整机流量","",-1,false);

    /** Only the selected UID contributes to counters. Other buckets are never stored. */
    static final class Reading {
        final long[] v=new long[SIZE];
        boolean matched;
        void add(Target t,int uid,boolean wifi,boolean foreground,boolean metered,
                 long rx,long tx,long rp,long tp) {
            if (!t.app() || t.shared || t.uid!=uid) return;
            matched=true;
            pair(RX,rx,tx); pair(RP,rp,tp);
            pair(wifi?WR:MR,rx,tx); pair(foreground?FR:BR,rx,tx);
            if (metered) pair(CR,rx,tx);
        }
        void pair(int i,long r,long s){ v[i]+=r; v[i+1]+=s; }
    }
    static final class Line {
        final int kind;
        final long at,span;
        final String note;
        final long[] bytes;
        Line(long at,int kind,String note,long span,long[] bytes) {
            this.at=at; this.kind=kind; this.note=note; this.span=span; this.bytes=bytes;
        }
        long rate(int i){return span<=0?0:Math.round(bytes[i]*1000d/span);}
        boolean quiet(){return kind==DATA && bytes[RX]==0 && bytes[TX]==0;}
    }
    static final class ViewData {
        long[] totals=new long[SIZE];
        long age,down,up,maxDown,maxUp,seen,missed,sampleAt=-1,events;
        boolean running,ending,ready,matched,changed,mobile,packets,correction;
        String notice,reason;
        List<Line> graph=new ArrayList<>(), log=new ArrayList<>();
        int count;
    }

    final Target target;
    final long epoch, origin;
    private boolean correction=false,running=true,ending=false,matched=false,changed=false,mobile=true,packets=true;
    private String notice="",reason="";
    private final ArrayDeque<Line> lines=new ArrayDeque<>();
    private final long[] totals=new long[SIZE];
    private long[] base;
    private long end,at=-1,down,up,maxDown,maxUp,seen,missed,events;
    Trace(Target target,long epoch,long origin) {
        this.target=target; this.epoch=epoch; this.origin=origin;
        system(0,target.app()?"已开启单应用追踪":"已开启整机统计");
        if(target.shared) system(0,"共享 UID · 仅记录应用事件");
    }
    synchronized boolean active(){return running;}
    synchronized boolean ending(){return ending;}
    synchronized void requestEnd(){ if (running) ending=true; }
    private void add(Line l) {
        if (!running) return;
        if (lines.size()==LIMIT) { lines.removeFirst(); missed++; }
        lines.addLast(l);
    }
    synchronized void system(long offset,String note) {
        add(new Line(Math.max(0,offset),SYS,note,0,null));
    }
    synchronized void appEvent(long wall,String pkg,String note) {
        if (!running || !target.app() || !target.pkg.equals(pkg) || wall<epoch) return;
        events++;
        add(new Line(wall-epoch,ACT,note,0,null));
    }
    synchronized void warn(long offset,String what) {
        if (!running || notice.equals(what)) return;
        notice=what;
        system(offset,what.isEmpty()?"统计已恢复":what);
    }
    synchronized void finish(long offset,String why) {
        if(!running) return;
        end=Math.max(0,offset); reason=why;
        system(end,why); running=false; ending=false;
    }
    synchronized void sample(long offset, Reading r) {
        if(!running || target.shared || offset<0 || offset<=at) return;
        long[] v=r.v;
        if(v[RX]<0 || v[TX]<0) {warn(offset,"设备未提供流量计数");return;}
        if(v[RP]<0 || v[TP]<0) packets=false;
        if(v[MR]<0 || v[MT]<0) mobile=false;
        matched |= r.matched;
        if(base!=null) {
            // A reset must not be counted as a transfer, nor create a fake peak.
            boolean reset=false;
            long[] d=new long[SIZE];
            for(int i=0;i<SIZE;i++) {
                if (v[i]<0 || base[i]<0) continue;
                if (v[i]<base[i]) {reset=true;continue;}
                d[i]=v[i]-base[i];
            }
            if(reset && target.app()) {
                // A transient missing UID bucket is not a zero baseline. Wait rather than
                // count the same historical bytes a second time on the next successful read.
                if(!correction)system(offset,"系统修订计数 · 暂停计入该区间");
                correction=true;
                return;
            }
            if(correction) system(offset,"系统计数已恢复");
            correction=false;
            if(reset) {
                system(offset,"计数器回退 · 已重设基线");
                down=up=0;
            } else {
                for(int i=0;i<SIZE;i++) totals[i]+=d[i];
                Line line=new Line(offset,DATA,"流量增量",offset-at,d);
                add(line);
                down=line.rate(RX); up=line.rate(TX);
                maxDown=Math.max(maxDown,down); maxUp=Math.max(maxUp,up);
                changed|=d[RX]+d[TX]>0;
                seen++;
            }
        } else system(offset,"已建立流量基线");
        base=v.clone(); at=offset;
    }
    synchronized ViewData view(long now,int filter,int limit) {
        ViewData s=new ViewData();
        s.totals=totals.clone(); s.running=running; s.ending=ending;
        s.age=running?Math.max(0,now):end; s.down=down; s.up=up;
        s.maxDown=maxDown; s.maxUp=maxUp; s.seen=seen; s.missed=missed;
        s.ready=base!=null; s.correction=correction; s.matched=matched; s.changed=changed;
        s.mobile=mobile; s.packets=packets; s.notice=notice; s.reason=reason;
        s.sampleAt=at; s.events=events;
        Iterator<Line> it=lines.descendingIterator();
        while(it.hasNext()) {
            Line l=it.next();
            if(l.kind==DATA && s.graph.size()<60) s.graph.add(l);
            if(limit==0 && s.graph.size()==60) break;
            if((filter==0 && !l.quiet()) || l.kind==filter) {
                s.count++;
                if(s.log.size()<limit) s.log.add(l);
            }
        }
        Collections.reverse(s.graph);
        s.log.sort((a,b)->Long.compare(b.at,a.at));
        return s;
    }

    /** No names, identifiers, class names or absolute timestamps leave the process. */
    void writeCsv(Writer out) throws IOException {
        List<Line> rows;
        synchronized(this) { rows=new ArrayList<>(lines); }
        rows.sort(Comparator.comparingLong(a->a.at));
        out.write("\uFEFFmode,elapsed_ms,kind,event,interval_ms,rx_bytes,tx_bytes,rx_packets,tx_packets,wifi_rx,wifi_tx,mobile_rx,mobile_tx,fg_rx,fg_tx,other_state_rx,other_state_tx,metered_rx,metered_tx\r\n");
        for(Line l:rows) {
            out.write((target.app()?"app":"device")+","+l.at+","+
                (l.kind==DATA?"traffic":l.kind==ACT?"activity":"session")+",\""+
                l.note.replace("\"","\"\"")+"\","+(l.kind==DATA?Long.toString(l.span):""));
            for(int i=0;i<SIZE;i++) {
                out.write(',');
                if(l.bytes==null || (!target.app() && (i==WR || i==WT || i>=FR)) ||
                   ((i==RP||i==TP) && !packets) || ((i==MR||i==MT) && !mobile)) continue;
                out.write(Long.toString(l.bytes[i]));
            }
            out.write("\r\n");
        }
    }
}
