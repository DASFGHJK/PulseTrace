package cn.pulsetrace.mobile;

import android.app.AlertDialog;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.pulsetrace.mobile.Visuals.*;
import static cn.pulsetrace.mobile.Trace.*;
import static cn.pulsetrace.mobile.MeterService.*;

final class Console {
    final MainActivity a;
    private final LinearLayout root;
    private final FrameLayout content;
    private final TextView[] tabs=new TextView[3],types=new TextView[4];
    private final View[] panels=new View[3];
    private final TextView[][] detail=new TextView[9][3];
    private final View[] tableRows=new View[9];
    private TextView privacy,who,what,pick,state,clockView,rx,tx,total,rTotal,tTotal,
            hint,action,save,subtitle,traceCount,erase,scopeTitle,subhead;
    private Chart chart;
    private Split split;
    private ImageView icon;
    private String iconKey;
    private ListView feed;
    private LogAdapter logAdapter;
    private int filter;
    int tab;

    Console(MainActivity activity) {
        a=activity;
        root=box(true);root.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=30) {
            a.getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,w)->{
                android.graphics.Insets in=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                v.setPadding(in.left,in.top,in.right,in.bottom);return w;
            });
        }
        a.setContentView(root);
        LinearLayout header=row();
        ImageView mark=new ImageView(a);mark.setImageResource(R.drawable.logo);
        header.addView(mark,d(34),d(34));gap(header,10);
        TextView word=txt("流迹",22,INK,true);grow(header,word);
        TextView nativeButton=button("SO 活动",WHITE,DEEP,()->a.startActivity(
                new android.content.Intent(a,SoActivity.class).putExtra("private",a.masked)));
        header.addView(nativeButton,-2,d(38));gap(header,7);
        privacy=button("",SUB,SOFT,()->a.privacy());
        header.addView(privacy,-2,d(38));gap(header,7);
        TextView help=button("?",INK,WHITE,()->a.help());
        help.setTextSize(17);help.setContentDescription("使用说明");
        header.addView(help,d(38),d(38));
        add(root,header,10,0);
        LinearLayout target=row();target.setBackground(bg(WHITE,16));
        target.setPadding(d(14),d(12),d(12),d(12));
        icon=new ImageView(a);icon.setPadding(d(6),d(6),d(6),d(6));icon.setBackground(bg(PALE,12));
        target.addView(icon,d(42),d(42));gap(target,11);
        LinearLayout info=box(true);
        who=txt("",16,INK,true);what=txt("",12,SUB,false);
        one(who);one(what);info.addView(who);add(info,what,3,0);
        grow(target,info);gap(target,6);
        pick=button("筛选应用",SEA,PALE,()->a.select());
        target.addView(pick,-2,d(38));target.setOnClickListener(v->a.select());
        add(root,target,14,0);
        LinearLayout group=row();group.setPadding(d(4),d(4),d(4),d(4));group.setBackground(bg(SOFT,13));
        for(int i=0;i<3;i++) {
            final int pos=i;
            tabs[i]=button(new String[]{"监控台","流量明细","追踪日志"}[i],SUB,0,()->page(pos));
            tabs[i].setPadding(0,0,0,0);group.addView(tabs[i],new LinearLayout.LayoutParams(0,d(37),1));
        }
        add(root,group,12,0);
        content=new FrameLayout(a);root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        panels[0]=overview();panels[1]=details();panels[2]=timeline();
        for(View p:panels)content.addView(p,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout dock=row();
        action=button("",WHITE,SEA,()->a.action());action.setTextSize(16);
        dock.addView(action,new LinearLayout.LayoutParams(0,d(52),1.55f));gap(dock,10);
        save=button("导出 CSV",SEA,WHITE,()->a.export());save.setTextSize(14);
        dock.addView(save,new LinearLayout.LayoutParams(0,d(52),1));
        add(root,dock,8,14);page(0);
    }
    int d(int n){return dp(a,n);}
    private LinearLayout box(boolean vertical) {
        LinearLayout b=new LinearLayout(a);
        b.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);return b;
    }
    private LinearLayout row(){LinearLayout r=box(false);r.setGravity(Gravity.CENTER_VERTICAL);return r;}
    private GradientDrawable bg(int color,int radius) {
        GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(d(radius));return drawable;
    }
    private TextView txt(String s,int size,int color,boolean bold) {
        TextView v=new TextView(a);v.setText(s);v.setTextSize(size);v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        return v;
    }
    private TextView button(String s,int fg,int background,Runnable callback) {
        TextView v=txt(s,13,fg,true);v.setGravity(Gravity.CENTER);v.setFocusable(true);
        v.setPadding(d(11),0,d(11),0);v.setBackground(bg(background,12));
        v.setOnClickListener(b->callback.run());
        v.setForeground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x201a8574),null,bg(WHITE,12)));
        return v;
    }
    private void one(TextView t){t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);}
    private void fit(TextView t,int min,int max) {
        t.setMaxLines(1);
        t.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,TypedValue.COMPLEX_UNIT_SP);
    }
    private void gap(LinearLayout b,int n){b.addView(new Space(a),d(n),1);}
    private void grow(LinearLayout b,View v){b.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private void add(LinearLayout b,View v,int top,int bottom) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        int side=b==root?d(18):0;
        p.setMargins(side,d(top),side,d(bottom));b.addView(v,p);
    }
    private ScrollView scroll(LinearLayout inner) {
        ScrollView s=new ScrollView(a);s.setVerticalScrollBarEnabled(false);
        inner.setPadding(d(18),d(12),d(18),d(4));s.addView(inner);return s;
    }
    private LinearLayout card(int color) {
        LinearLayout c=box(true);c.setBackground(bg(color,19));
        c.setPadding(d(17),d(16),d(17),d(16));return c;
    }
    private TextView reading(LinearLayout row,String label,int color) {
        LinearLayout col=box(true);
        col.addView(txt(label,13,color,true));
        TextView v=txt("",25,WHITE,true);fit(v,12,26);v.setHeight(d(37));add(col,v,4,0);
        grow(row,col);return v;
    }
    private View overview() {
        LinearLayout group=box(true),dark=card(DEEP);
        LinearLayout heading=row();
        state=txt("",13,DIM,true);grow(heading,state);
        clockView=txt("",14,DIM,false);clockView.setTypeface(Typeface.MONOSPACE);heading.addView(clockView);
        dark.addView(heading);
        LinearLayout rates=row();
        rx=reading(rates,"↓  下载",MINT);gap(rates,8);tx=reading(rates,"↑  上传",BLUE);
        add(dark,rates,19,0);
        chart=new Chart(a);dark.addView(chart,-1,d(107));group.addView(dark);
        LinearLayout usage=card(WHITE);
        LinearLayout head=row();grow(head,txt("本次用量",15,INK,true));
        total=txt("",20,INK,true);head.addView(total);usage.addView(head);
        split=new Split(a);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,d(7));
        p.setMargins(0,d(14),0,d(11));usage.addView(split,p);
        LinearLayout numbers=row();
        rTotal=txt("",13,SEA,true);grow(numbers,rTotal);tTotal=txt("",13,AZURE,true);
        tTotal.setGravity(Gravity.END);grow(numbers,tTotal);usage.addView(numbers);
        add(group,usage,12,0);
        hint=txt("",13,SUB,false);hint.setLineSpacing(d(3),1);
        add(group,hint,12,4);
        return scroll(group);
    }
    private View details() {
        LinearLayout group=box(true);
        LinearLayout table=card(WHITE);
        scopeTitle=txt("本次会话",16,INK,true);add(table,scopeTitle,0,13);
        LinearLayout labels=row();grow(labels,txt("统计项",12,SUB,false));
        for(String s:new String[]{"下载","上传"}) {
            TextView v=txt(s,12,SUB,false);v.setGravity(Gravity.END);grow(labels,v);
        }
        add(table,labels,0,3);
        for(int i=0;i<detail.length;i++) {
            LinearLayout line=row();tableRows[i]=line;
            line.setPadding(0,d(11),0,d(11));
            for(int j=0;j<3;j++) {
                TextView t=txt("",13,j==0?SUB:j==1?SEA:AZURE,j!=0);
                if(j>0) t.setGravity(Gravity.END);
                fit(t,10,14);t.setHeight(d(21));detail[i][j]=t;grow(line,t);
            }
            table.addView(line);
        }
        group.addView(table);
        subtitle=txt("",13,SUB,false);subtitle.setLineSpacing(d(4),1);
        add(group,subtitle,13,8);
        return scroll(group);
    }
    private View timeline() {
        LinearLayout group=box(true);group.setPadding(d(18),d(8),d(18),0);
        LinearLayout line=row();
        for(int i=0;i<4;i++){
            final int pos=i;
            types[i]=button(new String[]{"全部","流量","活动","会话"}[i],SUB,0,()->{
                filter=pos;render();feed.setSelection(0);
            });
            types[i].setPadding(0,0,0,0);
            line.addView(types[i],new LinearLayout.LayoutParams(0,d(36),1));
        }
        group.addView(line);
        LinearLayout count=row();
        traceCount=txt("",12,SUB,false);grow(count,traceCount);
        erase=button("清空",RED,0,()->a.clear());count.addView(erase,-2,d(43));group.addView(count);
        FrameLayout stack=new FrameLayout(a);stack.setBackground(bg(WHITE,16));
        feed=new ListView(a);feed.setDivider(new ColorDrawable(SOFT));feed.setDividerHeight(1);
        feed.setPadding(d(13),d(4),d(13),d(4));feed.setVerticalScrollBarEnabled(false);
        logAdapter=new LogAdapter();feed.setAdapter(logAdapter);
        TextView blank=txt("暂无此类记录",14,SUB,false);blank.setGravity(Gravity.CENTER);
        feed.setEmptyView(blank);
        stack.addView(blank);stack.addView(feed);
        feed.setOnItemClickListener((p,v,i,id)->showLine(logAdapter.getItem(i)));
        group.addView(stack,new LinearLayout.LayoutParams(-1,0,1));return group;
    }
    void reset() {
        filter=0;feed.setSelection(0);
        for(View p:panels)p.scrollTo(0,0);
        page(0);
    }
    void page(int pos) {
        tab=pos;
        for(int i=0;i<3;i++) {
            panels[i].setVisibility(i==pos?View.VISIBLE:View.GONE);
            tabs[i].setTextColor(i==pos?INK:SUB);
            tabs[i].setBackground(bg(i==pos?WHITE:0,10));tabs[i].setSelected(i==pos);
        }
        render();
    }
    private void target(boolean active) {
        boolean app=choice.app(),hidden=app && a.masked;
        who.setText(!app?"整机流量":hidden?"已选一个应用":choice.name);
        what.setText(app?(choice.shared?"共享 UID · 仅活动事件":hidden?"应用信息已遮罩":choice.pkg):"所有网络接口 · 约 1 秒采样");
        String key=hidden?"mask":choice.pkg;
        if(!key.equals(iconKey)) {
            iconKey=key;
            int padding=d(!app || hidden?7:2);
            icon.setPadding(padding,padding,padding,padding);icon.clearColorFilter();
            if(!app || hidden) {
                icon.setImageResource(hidden?android.R.drawable.ic_lock_lock:R.drawable.ic_meter);icon.setColorFilter(SEA);
            } else try {icon.setImageDrawable(a.getPackageManager().getApplicationIcon(choice.pkg));}
            catch(android.content.pm.PackageManager.NameNotFoundException e){icon.setImageResource(R.drawable.logo);}
        }
        pick.setText(active?"已锁定":app?"更换应用":"筛选应用");
        pick.setBackground(bg(!active?PALE:SOFT,11));pick.setTextColor(!active?SEA:SUB);
        privacy.setText(a.masked?"隐私已开":"隐私遮罩");
        privacy.setBackground(bg(a.masked?PALE:SOFT,12));privacy.setTextColor(a.masked?SEA:SUB);
    }
    void render() {
        Trace t=current;
        ViewData s=t==null?new ViewData():t.view(SystemClock.elapsedRealtime()-t.origin,filter,tab==2?500:0);
        boolean live=s.running,app=choice.app(),shared=choice.shared;
        target(live);
        action.setText(live?(s.ending?"正在结束…":"停止监控"):t==null?"开启监控":"重新开启");
        action.setBackground(bg(live?RED:SEA,15));action.setEnabled(!s.ending);
        save.setEnabled(!live && t!=null);save.setTextColor(save.isEnabled()?SEA:0xff87979e);
        if(tab==2){showLog(s,t!=null);return;}
        if(tab==1){showDetails(s);return;}
        state.setText(t==null?"●  等待开启":!live?"●  已停止":shared?"●  仅记录活动":!s.ready?"●  建立基线中":app?"●  单应用 · 区间均速":"●  实时监控中");
        state.setTextColor(live?MINT:DIM);
        clockView.setText(clock(s.age));
        boolean unknown=app && !s.changed;
        boolean hasRate=s.seen>0 && !unknown && !s.correction && (s.notice==null || s.notice.isEmpty());
        rx.setText(hasRate?bytes(s.down)+"/s":"—");tx.setText(hasRate?bytes(s.up)+"/s":"—");
        chart.show(unknown?Collections.emptyList():s.graph,t==null?"开启后显示收发趋势":
                shared?"流量无法独立归属":!live?"没有可显示的增量":app?"等待系统上报流量":"正在获取样本");
        boolean valid=s.seen>0 && !unknown;
        total.setText(valid?bytes(s.totals[RX]+s.totals[TX]):"—");
        split.show(s.totals[RX],s.totals[TX]);
        rTotal.setText("↓  "+(valid?bytes(s.totals[RX]):"—"));tTotal.setText("↑  "+(valid?bytes(s.totals[TX]):"—"));
        String copy=app?"约每 16 秒查询一次。未上报不等于没有流量。":"点「筛选应用」可只追踪一个应用的流量和活动。";
        if(shared)copy="该应用与其他应用共用 UID。无法单独区分流量，仅显示所选包名的活动事件。";

        else if(live && !app)copy="每秒读取整机收发计数，可从通知栏随时停止。";
        else if(t==null && app)copy="开启后，等基线就绪再切换到目标应用。"+copy;
        if(t!=null && !live)copy=s.reason+" · "+s.seen+" 个区间，"+s.events+" 条活动。"+(app?copy:"可在追踪日志中查看或导出。");
        if(live && app && !shared && !s.ready)copy="正在等待系统建立基线，最长约 16 秒。就绪后再切换到所选应用。";
        if(live && app && !shared && s.ready) {
            long left=Math.max(0,(Trace.PERIOD+s.sampleAt-s.age+999)/1000);
            copy="基线已就绪 · "+(left>0?"约 "+left+" 秒后查询":"正在查询")+" · "+s.events+" 条活动。切到目标应用操作，等统计更新后再停止。";
        }
        if(!live && app && !shared && t!=null) copy=s.reason+" · "+s.events+" 条活动 · "+
                (s.seen>0?"流量截至 +"+clock(s.sampleAt)+"，末段可能未入账。":"没有完整流量区间，下次请等待至少 16 秒。");
        if(live && s.correction)copy="系统计数正在修订，保留前次累计，等待完整统计。";
        if(live && !s.notice.isEmpty())copy=s.notice;
        hint.setText(copy);
    }
    private void pair(int i,String key,String r,String t,boolean show) {
        tableRows[i].setVisibility(show?View.VISIBLE:View.GONE);
        detail[i][0].setText(key);detail[i][1].setText(r);detail[i][2].setText(t);
    }
    private void showDetails(ViewData s) {
        boolean app=choice.app();long[] v=s.totals;boolean ok=s.seen>0 && (!app||s.changed);
        scopeTitle.setText("本次会话   "+clock(s.age));
        pair(0,"累计用量",ok?bytes(v[RX]):"—",ok?bytes(v[TX]):"—",true);
        pair(1,"区间峰值",ok?bytes(s.maxDown)+"/s":"—",ok?bytes(s.maxUp)+"/s":"—",true);
        pair(2,"数据包",ok&&s.packets?Long.toString(v[RP]):"—",ok&&s.packets?Long.toString(v[TP]):"—",true);
        pair(3,"移动网络",ok&&s.mobile?bytes(v[MR]):"—",ok&&s.mobile?bytes(v[MT]):"—",true);
        pair(4,app?"Wi-Fi":"非移动网络",ok&&s.mobile?bytes(app?v[WR]:Math.max(0,v[RX]-v[MR])):"—",
            ok&&s.mobile?bytes(app?v[WT]:Math.max(0,v[TX]-v[MT])):"—",true);
        pair(5,"前台用量",ok?bytes(v[FR]):"—",ok?bytes(v[FT]):"—",app);
        pair(6,"其他状态",ok?bytes(v[BR]):"—",ok?bytes(v[BT]):"—",app);
        pair(7,"按量计费",ok?bytes(v[CR]):"—",ok?bytes(v[CT]):"—",app);
        pair(8,"最近区间",ok&&!s.correction?bytes(s.down)+"/s":"—",ok&&!s.correction?bytes(s.up)+"/s":"—",true);
        String note=choice.shared?"共享 UID，仅显示应用事件。":app?
            "仅统计 Wi-Fi 与移动网络。网络类型、前台状态与计费是同一流量的不同维度，请勿相加。其他状态指系统未归入前台的用量。延迟入账可能使短时峰值偏高。":
            "非移动网络为整机总量减去移动网络，包括 Wi-Fi、以太网等接口。不同计数器的采样时刻可能略有偏差。";
        subtitle.setText("采样区间 "+s.seen+"   ·   应用活动 "+s.events+
            (s.sampleAt>=0?"   ·   最近 +"+clock(s.sampleAt):"")+"\n\n"+note);
    }
    private void showLog(ViewData s,boolean exists) {
        for(int i=0;i<4;i++){
            types[i].setBackground(bg(i==filter?DEEP:0,10));
            types[i].setTextColor(i==filter?WHITE:SUB);
        }
        erase.setEnabled(exists&&!s.running);erase.setAlpha(erase.isEnabled()?1:.42f);
        traceCount.setText((s.count>500?"最近 500 / ":"共 ")+s.count+" 条"+
            (s.missed>0?" · 已滚动移除 "+s.missed:filter==0?" · 已隐藏零增量":" · 点击记录看详情"));
        logAdapter.rows=s.log;logAdapter.notifyDataSetChanged();
    }
    private void showLine(Line l) {
        String text="相对时间   +"+l.at+" ms";
        if(l.kind==DATA) {
            long[] v=l.bytes;
            text+="\n采样时长   "+l.span+" ms\n\n下载   "+v[RX]+" B\n上传   "+v[TX]+" B";
            if(current!=null && current.view(SystemClock.elapsedRealtime()-current.origin,0,0).packets)
                text+="\n收包   "+v[RP]+"\n发包   "+v[TP];
            if(choice.app())text+="\n\nWi-Fi   ↓ "+bytes(v[WR])+"   ↑ "+bytes(v[WT])+
                    "\n移动   ↓ "+bytes(v[MR])+"   ↑ "+bytes(v[MT])+
                    "\n前台   ↓ "+bytes(v[FR])+"   ↑ "+bytes(v[FT]);
        }
        new AlertDialog.Builder(a).setTitle(l.note).setMessage(text).setPositiveButton("关闭",null).show();
    }
    private final class LogAdapter extends BaseAdapter {
        List<Line> rows=Collections.emptyList();
        public int getCount(){return rows.size();}
        public Line getItem(int pos){return rows.get(pos);}
        public long getItemId(int pos){return pos;}
        public View getView(int pos,View old,ViewGroup parent) {
            LinearLayout bar=(LinearLayout)old;
            if(bar==null) {
                bar=row();bar.setPadding(0,d(13),0,d(13));
                TextView stamp=txt("",11,SUB,false);stamp.setTypeface(Typeface.MONOSPACE);
                bar.addView(stamp);gap(bar,10);grow(bar,txt("",13,INK,true));
            }
            Line l=getItem(pos);
            ((TextView)bar.getChildAt(0)).setText("+"+clock(l.at));
            TextView entry=(TextView)bar.getChildAt(2);
            entry.setText(l.kind==DATA?"↓ "+bytes(l.bytes[RX])+"    ↑ "+bytes(l.bytes[TX]):l.note);
            entry.setTextColor(l.kind==ACT?AZURE:l.kind==SYS?SUB:SEA);
            return bar;
        }
    }
}
