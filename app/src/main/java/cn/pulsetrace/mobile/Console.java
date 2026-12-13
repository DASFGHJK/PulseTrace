package cn.pulsetrace.mobile;

import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.pulsetrace.mobile.Visuals.*;
import static cn.pulsetrace.mobile.Trace.*;
import static cn.pulsetrace.mobile.MeterService.*;

final class Console extends Skin {
    final MainActivity a;
    private final LinearLayout root;
    private final FrameLayout content;
    private final TextView[] tabs=new TextView[3],types=new TextView[4];
    private final View[] panels=new View[3];
    private final TextView[][] detail=new TextView[9][3];
    private final View[] tableRows=new View[9];
    private ImageView privacy;
    private TextView who,what,pick,state,clockView,rx,tx,total,rTotal,tTotal,
            hint,action,save,subtitle,traceCount,erase,scopeTitle,subhead;
    private Chart chart;
    private Split split;
    private ImageView icon;
    private String iconKey;
    private ListView feed;
    private LogAdapter logAdapter;
    int filter;
    int tab;

    Console(MainActivity activity) {
        super(activity);a=activity;
        root=box(true);root.setBackgroundColor(PAPER);
        if(Build.VERSION.SDK_INT>=30){
            a.getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,w)->{
                android.graphics.Insets in=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                int extra=Math.max(0,(v.getResources().getDisplayMetrics().widthPixels-in.left-in.right-d(760))/2);
                v.setPadding(in.left+extra,in.top,in.right+extra,in.bottom);return w;
            });
        }
        a.setContentView(root);
        LinearLayout header=row();
        ImageView mark=new ImageView(a);mark.setImageResource(R.drawable.logo);
        header.addView(mark,d(36),d(36));gap(header,10);
        header.addView(txt("流迹",22,INK,true));gap(header,8);
        TextView word=txt("PULSETRACE",11,SUB,true);word.setLetterSpacing(.12f);one(word);grow(header,word);
        if(narrow||shortScreen)word.setText("");
        privacy=iconButton("隐私遮罩",R.drawable.ui_eye,a::privacy);
        header.addView(privacy,d(44),d(44));gap(header,8);
        header.addView(iconButton("使用说明",R.drawable.ui_help,a::help),d(44),d(44));
        LinearLayout target=row();target.setBackground(surface(18));
        target.setPadding(d(12),d(10),d(10),d(10));
        icon=new ImageView(a);icon.setBackground(bg(PALE,13));
        target.addView(icon,d(40),d(40));gap(target,11);
        LinearLayout info=box(true);
        who=txt("",16,INK,true);what=txt("",12,SUB,false);
        one(who);one(what);info.addView(who);add(info,what,3,0);
        grow(target,info);gap(target,5);
        pick=button("筛选应用",SEA,PALE,a::select);
        target.addView(pick,d(narrow?81:104),d(40));target.setOnClickListener(v->a.select());
        if(shortScreen && a.getResources().getConfiguration().screenWidthDp>=560){
            LinearLayout both=row();grow(both,header);gap(both,16);grow(both,target);add(root,both,4,0);
        }else{
            add(root,header,8,0);add(root,target,12,0);
        }
        LinearLayout group=segmented();
        for(int i=0;i<3;i++){
            final int pos=i;
            tabs[i]=button(new String[]{"监控台","流量明细","追踪日志"}[i],SUB,0,()->page(pos));
            tabs[i].setPadding(0,0,0,0);stretch(group,tabs[i],shortScreen?32:38);
        }
        add(root,group,shortScreen?5:12,0);
        content=new FrameLayout(a);fill(root,content);
        panels[0]=overview();panels[1]=details();panels[2]=timeline();
        for(View p:panels)content.addView(p,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout dock=row();
        action=button("开启监控",WHITE,PRIMARY,a::action);fit(action,13,16);
        dock.addView(action,new LinearLayout.LayoutParams(0,d(shortScreen?44:52),1.58f));gap(dock,10);
        save=button("导出 CSV",SEA,CARD,a::export);
        dock.addView(save,new LinearLayout.LayoutParams(0,d(shortScreen?44:52),1));
        add(root,dock,8,shortScreen?5:12);page(0);
    }
    private void add(LinearLayout b,View v,int top,int bottom) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        int inset=b==root?side():0;
        p.setMargins(inset,d(top),inset,d(bottom));b.addView(v,p);
    }
    private ScrollView scroll(LinearLayout inner){
        ScrollView s=new ScrollView(a);s.setVerticalScrollBarEnabled(false);
        inner.setPadding(side(),d(12),side(),d(4));s.addView(inner);return s;
    }
    private LinearLayout card(boolean dark){
        LinearLayout c=box(true);c.setBackground(dark?hero():surface(18));
        c.setPadding(d(16),d(14),d(16),d(14));return c;
    }
    private TextView reading(LinearLayout row,String name,int color,int icon){
        LinearLayout col=box(true);
        TextView caption=txt(name,13,color,true);leading(caption,icon,color,15);
        col.addView(caption);
        TextView v=txt("",24,WHITE,true);fit(v,12,26);v.setHeight(d(34));add(col,v,2,0);
        grow(row,col);return v;
    }
    private LinearLayout shortcut(String title,int iconId,boolean debug){
        LinearLayout tile=row();tile.setBackground(surface(16));
        tile.setPadding(d(narrow?8:12),d(11),d(8),d(11));
        ImageView glyph=icon(iconId,debug?AZURE:SEA,7);
        glyph.setBackground(bg(debug?SKY:PALE,11));tile.addView(glyph,d(34),d(34));gap(tile,8);
        TextView text=txt(title,14,INK,true);fit(text,11,15);text.setGravity(Gravity.CENTER_VERTICAL);stretch(tile,text,34);
        tile.addView(icon(R.drawable.ui_arrow,SUB,1),d(18),d(18));
        press(tile,()->a.startActivity(new android.content.Intent(a,debug?DebugActivity.class:SoActivity.class)
            .putExtra("private",a.masked)));
        return tile;
    }
    private View overview(){
        LinearLayout group=box(true),dark=card(true),heading=row();
        state=txt("",12,DIM,true);state.setPadding(d(10),d(5),d(10),d(5));
        one(state);heading.addView(state);grow(heading,new Space(a));
        clockView=txt("",14,WHITE,false);clockView.setTypeface(Typeface.MONOSPACE);
        leading(clockView,R.drawable.ui_timer,DIM,15);heading.addView(clockView);
        dark.addView(heading);
        LinearLayout rates=row();
        rx=reading(rates,"下载速率",MINT,R.drawable.ui_down);
        gap(rates,8);tx=reading(rates,"上传速率",BLUE,R.drawable.ui_up);
        add(dark,rates,14,0);
        chart=new Chart(a);
        int screen=a.getResources().getConfiguration().screenHeightDp;
        dark.addView(chart,-1,d(Math.max(84,Math.min(150,screen-718))));
        dark.setPadding(d(17),d(15),d(17),d(10));group.addView(dark);
        LinearLayout usage=card(false);
        LinearLayout head=row();grow(head,txt("本次用量",15,INK,true));
        total=txt("",19,INK,true);head.addView(total);usage.addView(head);
        split=new Split(this);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,d(6));
        p.setMargins(0,d(11),0,d(11));usage.addView(split,p);
        LinearLayout numbers=row();
        rTotal=txt("",13,SEA,true);tTotal=txt("",13,AZURE,true);
        fit(rTotal,10,13);fit(tTotal,10,13);
        stretch(numbers,rTotal,20);tTotal.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        stretch(numbers,tTotal,20);usage.addView(numbers);
        add(group,usage,12,0);
        LinearLayout links=row();grow(links,shortcut("SO 活动",R.drawable.ui_chip,false));gap(links,10);
        grow(links,shortcut("应用联调",R.drawable.ui_chain,true));add(group,links,12,0);
        hint=txt("",12,SUB,false);hint.setLineSpacing(d(3),1);
        add(group,hint,11,4);
        return scroll(group);
    }
    private View details() {
        LinearLayout group=box(true);
        LinearLayout table=card(false);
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
                t.setGravity(Gravity.CENTER_VERTICAL|(j>0?Gravity.END:Gravity.START));
                fit(t,10,14);t.setHeight(d(21));detail[i][j]=t;grow(line,t);
            }
            if(i==1||i==3||i==8)divider(table);
            table.addView(line);
        }
        group.addView(table);
        subtitle=txt("",13,SUB,false);subtitle.setLineSpacing(d(4),1);
        add(group,subtitle,13,8);
        return scroll(group);
    }
    private View timeline() {
        LinearLayout group=box(true);group.setPadding(side(),d(8),side(),0);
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
        FrameLayout stack=new FrameLayout(a);stack.setBackground(surface(16));
        feed=new ListView(a);feed.setDivider(new ColorDrawable(LINE));feed.setDividerHeight(1);
        feed.setPadding(d(13),d(4),d(13),d(4));feed.setVerticalScrollBarEnabled(false);
        logAdapter=new LogAdapter();feed.setAdapter(logAdapter);
        TextView blank=txt("尚无匹配的记录",14,SUB,false);blank.setGravity(Gravity.CENTER);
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
            selected(tabs[i],i==pos);
        }
        render();
    }
    private void target(boolean active) {
        boolean app=choice.app(),hidden=app && a.masked;
        who.setText(!app?"整机流量":hidden?"已选一个应用":choice.name);
        what.setText(app?(choice.shared?"共享 UID · 仅活动事件":hidden?"应用信息已遮罩":choice.pkg) :narrow||shortScreen?"每秒采样":"所有网络接口 · 约 1 秒采样");
        String key=hidden?"mask":choice.pkg;
        if(!key.equals(iconKey)) {
            iconKey=key;
            int padding=d(!app || hidden?9:2);
            icon.setPadding(padding,padding,padding,padding);icon.clearColorFilter();
            if(!app || hidden) {
                icon.setImageResource(hidden?R.drawable.ui_lock:R.drawable.ui_globe);icon.setColorFilter(SEA);
            } else try {icon.setImageDrawable(a.getPackageManager().getApplicationIcon(choice.pkg));}
            catch(android.content.pm.PackageManager.NameNotFoundException e){icon.setImageResource(R.drawable.logo);}
        }
        pick.setText(active?"已锁定":app?"更换应用":"筛选应用");
        pick.setBackground(bg(!active?PALE:SOFT,11));pick.setTextColor(!active?SEA:SUB);
        leading(pick,narrow?0:active?R.drawable.ui_lock:R.drawable.ui_tune,active?SUB:SEA,16);
        privacy.setImageResource(a.masked?R.drawable.ui_mask:R.drawable.ui_eye);
        privacy.setContentDescription(a.masked?"隐私遮罩已开启，点按关闭":"隐私遮罩已关闭，点按开启");
        privacy.setBackground(a.masked?bg(PALE,15):surface(15));privacy.setColorFilter(a.masked?SEA:INK);
    }
    void render() {
        Trace t=current;
        ViewData s=t==null?new ViewData():t.view(SystemClock.elapsedRealtime()-t.origin,filter,tab==2?500:0);
        boolean live=s.running,app=choice.app(),shared=choice.shared;
        target(live);
        action.setText(live?(s.ending?"正在结束…":"停止监控"):t==null?"开启监控":"重新开启");
        action.setBackground(bg(live?0xffb93639:PRIMARY,15));
        leading(action,live?R.drawable.ui_stop:R.drawable.ui_play,WHITE,16);action.setEnabled(!s.ending);
        save.setEnabled(!live && t!=null);save.setTextColor(save.isEnabled()?SEA:SUB);
        leading(save,R.drawable.ui_save,save.isEnabled()?SEA:SUB,17);save.setAlpha(save.isEnabled()?1f:.64f);
        if(tab==2){showLog(s,t!=null);return;}
        if(tab==1){showDetails(s);return;}
        state.setText(t==null?"●  等待开启":!live?"●  已停止":shared?"●  仅记录活动":!s.ready?"●  建立基线中":app?"●  单应用 · 区间均速":"●  实时监控中");
        state.setTextColor(live?MINT:DIM);state.setBackground(bg(live?0x2433d6a1:0x20ffffff,14));
        clockView.setText(clock(s.age));
        boolean unknown=app && !s.changed;
        boolean hasRate=s.seen>0 && !unknown && !s.correction && (s.notice==null || s.notice.isEmpty());
        rx.setText(hasRate?bytes(s.down)+"/s":"—");tx.setText(hasRate?bytes(s.up)+"/s":"—");
        chart.show(unknown?Collections.emptyList():s.graph,t==null?"开启后显示收发趋势":
                shared?"流量无法独立归属":!live?"没有可显示的增量":app?"等待系统上报流量":"正在获取样本");
        boolean valid=s.seen>0 && !unknown;
        total.setText(valid?bytes(s.totals[RX]+s.totals[TX]):"—");
        split.show(s.totals[RX],s.totals[TX]);
        rTotal.setText("↓  下载  "+(valid?bytes(s.totals[RX]):"—"));tTotal.setText("↑  上传  "+(valid?bytes(s.totals[TX]):"—"));
        String copy=app?"约每 16 秒查询一次。未上报不等于没有流量。":"默认统计整机流量。可点「筛选应用」切换为单个应用。";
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
            types[i].setBackground(bg(i==filter?PRIMARY:0,10));
            types[i].setTextColor(i==filter?WHITE:SUB);
        }
        erase.setEnabled(exists&&!s.running);erase.setAlpha(erase.isEnabled()?1:.42f);
        traceCount.setText((s.count>500?"最近 500 / ":"共 ")+s.count+" 条"+
            (s.missed>0?" · 已滚动移除 "+s.missed:filter==0?" · 已隐藏零增量":" · 点击记录看详情"));
        logAdapter.rows=s.log;logAdapter.notifyDataSetChanged();
    }
    private void showLine(Line l) {
        Detail view=new Detail(l.note).item("相对时间","+"+l.at+" ms");
        if(l.kind==DATA) {
            long[] v=l.bytes;
            view.item("采样时长",l.span+" ms").item("下载",v[RX]+" B").item("上传",v[TX]+" B");
            if(current!=null && current.view(SystemClock.elapsedRealtime()-current.origin,0,0).packets)
                view.item("收包 / 发包",v[RP]+" / "+v[TP]);
            if(choice.app())view.group("下载 / 上传").item("Wi-Fi",bytes(v[WR])+" / "+bytes(v[WT]))
                .item("移动网络",bytes(v[MR])+" / "+bytes(v[MT]))
                .item("前台",bytes(v[FR])+" / "+bytes(v[FT]));
        }
        view.show();
    }
    private final class LogAdapter extends BaseAdapter {
        List<Line> rows=Collections.emptyList();
        public int getCount(){return rows.size();}
        public Line getItem(int pos){return rows.get(pos);}
        public long getItemId(int pos){return pos;}
        public View getView(int pos,View old,ViewGroup parent) {
            LinearLayout bar=(LinearLayout)old;
            if(bar==null) {
                bar=row();bar.setPadding(0,d(12),0,d(12));
                TextView badge=txt("",11,SUB,true);badge.setGravity(Gravity.CENTER);
                bar.addView(badge,d(38),d(25));gap(bar,9);
                grow(bar,txt("",13,INK,true));gap(bar,6);
                TextView stamp=txt("",11,SUB,false);stamp.setTypeface(Typeface.MONOSPACE);bar.addView(stamp);
            }
            Line l=getItem(pos);
            TextView badge=(TextView)bar.getChildAt(0);
            badge.setText(l.kind==DATA?"流量":l.kind==ACT?"活动":"会话");
            badge.setTextColor(l.kind==DATA?SEA:l.kind==ACT?AZURE:SUB);
            badge.setBackground(bg(l.kind==DATA?PALE:l.kind==ACT?SKY:SOFT,8));
            ((TextView)bar.getChildAt(4)).setText(clock(l.at));
            TextView entry=(TextView)bar.getChildAt(2);
            entry.setText(l.kind==DATA?"↓ "+bytes(l.bytes[RX])+"    ↑ "+bytes(l.bytes[TX]):l.note);
            return bar;
        }
    }
}
