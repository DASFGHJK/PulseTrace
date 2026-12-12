package cn.pulsetrace.mobile;

import java.io.*;
import static cn.pulsetrace.mobile.Trace.*;

public final class CoreTest {
    private static final Target ONE=new Target("Example","sample.app",20001,false);
    private static int passed;
    private static void check(boolean condition,String label){
        if(!condition)throw new AssertionError(label);
        System.out.println("PASS "+label);passed++;
    }
    private static Reading read(long rx,long tx) {
        Reading r=new Reading();
        r.add(ONE,ONE.uid,true,true,false,rx,tx,12,3);
        return r;
    }
    private static String csv(Trace t)throws Exception {
        StringWriter out=new StringWriter();t.writeCsv(out);return out.toString();
    }
    public static void main(String[] args)throws Exception {
        Trace t=new Trace(ONE,10000,0);
        Reading first=read(2000,200);
        first.add(ONE,99999,true,true,true,800000,800000,22,900);
        check(first.v[RX]==2000 && first.v[CR]==0,"foreign UID rejected before aggregation");
        t.sample(0,first);
        check(t.view(0,0,0).totals[RX]==0,"pre-session bytes excluded");
        Reading second=read(2250,250);
        second.add(ONE,ONE.uid,false,false,true,750,250,50,20);
        t.sample(2000,second);
        ViewData s=t.view(2100,0,10);
        check(s.down==500 && s.up==150 && s.age==2100,"elapsed-time rates");
        check(s.totals[MR]==750 && s.totals[WR]==250 && s.totals[RX]==1000,"transport split");
        check(s.totals[FR]==250 && s.totals[BR]==750 && s.totals[CT]==250,"overlapping accounting dimensions");
        check(s.totals[RP]==50 && s.totals[TP]==20,"packet deltas");
        t.sample(2000,second);t.sample(1900,second);
        check(t.view(2000,0,0).seen==1,"duplicate and stale clock readings ignored");
        t.appEvent(10200,"sample.app.other","wrong-other");
        t.appEvent(9900,ONE.pkg,"wrong-before-start");
        t.appEvent(10400,ONE.pkg,"页面进入前台");
        check(t.view(2000,ACT,5).count==1 && t.view(2000,ACT,5).log.get(0).at==400,"strict package and session window");
        t.sample(3000,new Reading());
        check(t.view(3000,0,0).correction,"transient UID loss marked");
        t.sample(4000,second);
        check(!t.view(4000,0,0).correction && t.view(4000,0,0).totals[RX]==1000,"recovered UID not counted twice");
        check(t.view(4000,DATA,10).count==2 && t.view(4000,0,10).log.stream().noneMatch(Line::quiet),"quiet rows only shown in traffic filter");
        t.finish(4100,"结束");String before=csv(t);
        t.sample(5000,read(8000,99));t.appEvent(15100,ONE.pkg,"wrong-after-stop");
        check(csv(t).equals(before) && t.view(9999,0,0).age==4100,"stop freezes the session");
        check(!before.contains(ONE.pkg) && !before.contains(ONE.name) && !before.contains("wrong") && !before.contains("20001"),"CSV excludes identities and foreign records");
        check(before.lines().allMatch(row->row.split(",",-1).length==19),"consistent 19-column CSV");
        Target shared=new Target("Shared","sample.shared",ONE.uid,true);
        Trace sh=new Trace(shared,1,0);sh.sample(0,first);sh.sample(1000,second);
        sh.appEvent(900,shared.pkg,"页面暂停");
        check(sh.view(2000,0,0).events==1 && sh.view(2000,0,0).seen==0,"shared UID retains events only");
        Trace all=new Trace(DEVICE,0,0);
        all.appEvent(1,ONE.pkg,"wrong-mode");
        all.sample(0,read(400,200));all.sample(1000,read(20,10));all.sample(2000,read(25,14));
        check(all.view(2000,0,0).totals[RX]==5 && all.view(2000,0,0).events==0,"device reset rebased and no app events retained");
        Trace many=new Trace(DEVICE,0,0);
        for(int i=0;i<LIMIT+20;i++)many.sample(i*1000L,read(10L*i,5L*i));
        ViewData ring=many.view(99999999,DATA,500);
        check(ring.missed>0 && ring.log.size()==500 && ring.graph.size()==60,"bounded retention and graph");
        check(ring.totals[RX]==10L*(LIMIT+19),"rolling log does not truncate totals");
        System.out.println(passed+" checks passed");
    }
}
