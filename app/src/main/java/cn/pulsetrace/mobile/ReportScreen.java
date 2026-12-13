package cn.pulsetrace.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;
import static cn.pulsetrace.mobile.Visuals.*;

abstract class ReportScreen extends Activity {
    static final int OPEN=71, SAVE=72;
    Skin ui;
    private LinearLayout header,panel,summary,footer,tools;
    private ScrollView welcome;
    private TextView title,tip,stamp,sort;
    private ImageView save;
    private final TextView[] figures=new TextView[4],fields=new TextView[4];
    private TextView[] tabs;
    private View[] actions;
    private int available;
    private boolean busy;
    EditText filter;
    ListView list;
    TextView empty;
    abstract void refresh();
    abstract void selectTab(int pos);
    abstract void save();
    abstract void showOrder();

    int d(int n){return ui.d(n);}
    LinearLayout box(boolean vertical){return ui.box(vertical);}
    TextView label(String s,int size,int color,boolean bold){return ui.txt(s,size,color,bold);}
    void gap(LinearLayout l,int n){ui.gap(l,n);}
    void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    static String us(long v){
        return v<1000?v+" µs":v<1000000?String.format(Locale.ROOT,"%.2f ms",v/1000.0):
            String.format(Locale.ROOT,"%.2f s",v/1000000.0);
    }
    void pick(){
        if(busy)return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(i,OPEN);}catch(RuntimeException e){notice("没有可用的文件选择器");}
    }
    void create(boolean debug,String[] names,BaseAdapter adapter,IntConsumer inspect,Runnable option,Runnable run,Runnable example){
        ui=new Skin(this);
        if(getIntent().getBooleanExtra("private",false))getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=box(true);
        root.setFocusableInTouchMode(true);root.requestFocus();root.setBackgroundColor(ui.PAPER);
        int top=ui.shortScreen?3:7,bottom=ui.shortScreen?4:12;
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            // Insets are applied before the layout pass, not in the middle of it.
            root.setOnApplyWindowInsetsListener((v,w)->{
                Insets in=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                int side=Math.max(ui.side(),(getResources().getDisplayMetrics().widthPixels-in.left-in.right-d(730))/2);
                v.setPadding(side+in.left,in.top+d(top),side+in.right,in.bottom+d(bottom));
                int h=v.getHeight()-v.getPaddingTop()-v.getPaddingBottom();
                if(h>0&&panel!=null){available=h;compact();}
                return w;
            });
        }else root.setPadding(ui.side(),d(top),ui.side(),d(bottom));
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int h=b-t-v.getPaddingTop()-v.getPaddingBottom();
            if(h!=available){available=h;v.post(this::compact);}
        });
        setContentView(root);
        header=box(false);
        LinearLayout bar=header;
        bar.addView(ui.iconButton("返回",R.drawable.ui_back,this::finish),d(44),d(44));gap(bar,10);
        TextView heading=label(debug?"应用联调":"SO 活动",20,ui.INK,true);ui.fit(heading,14,20);
        heading.setGravity(Gravity.CENTER_VERTICAL);ui.stretch(bar,heading,44);
        TextView more=ui.button(debug?"环境":"应用联调",ui.SEA,ui.PALE,option);
        if(!ui.narrow)ui.leading(more,debug?R.drawable.ui_chip:R.drawable.ui_chain,ui.SEA,16);
        bar.addView(more,-2,d(42));gap(bar,7);
        save=ui.iconButton("导出 CSV",R.drawable.ui_save,this::save);
        bar.addView(save,d(44),d(44));root.addView(bar);
        welcome=welcome(debug,option,run,example);ui.fill(root,welcome);
        panel=box(true);ui.fill(root,panel);
        summary=box(true);summary.setBackground(ui.hero());summary.setPadding(d(15),d(12),d(15),d(13));
        LinearLayout line=box(false);
        title=label("",14,WHITE,true);ui.one(title);ui.grow(line,title);
        stamp=label("",12,MINT,true);line.addView(stamp);summary.addView(line);
        gap(summary,10);
        LinearLayout stats=box(false);
        for(int i=0;i<4;i++){
            LinearLayout col=box(true);
            figures[i]=label("",21,WHITE,true);ui.fit(figures[i],12,21);col.addView(figures[i],-1,d(26));
            fields[i]=label("",12,DIM,false);ui.one(fields[i]);col.addView(fields[i]);
            if(i>0){
                View divider=new View(this);divider.setBackgroundColor(0x32ffffff);stats.addView(divider,1,d(30));gap(stats,12);
            }
            ui.grow(stats,col);
        }
        summary.addView(stats);gap(panel,9);panel.addView(summary);
        filter=new EditText(this);
        LinearLayout search=ui.search(filter,ui.narrow?(debug?"函数、状态码、#编号":"库名、函数或线程"):debug?"函数、库名、方法、状态码或 #编号":"库名、函数或线程 ID",this::refresh);
        boolean wide=ui.shortScreen&&getResources().getConfiguration().screenWidthDp>=560;
        LinearLayout searchRow=wide?box(false):panel;
        if(wide){
            searchRow.addView(search,new LinearLayout.LayoutParams(0,d(44),.9f));gap(searchRow,8);panel.addView(searchRow);
        }else{
            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,d(46));sp.topMargin=d(9);
            panel.addView(search,sp);
        }
        LinearLayout types=ui.segmented();tabs=new TextView[names.length];
        for(int i=0;i<names.length;i++){
            int j=i;
            tabs[i]=ui.button(names[i],ui.SUB,0,()->{ui.hideKeyboard(filter);selectTab(j);});
            tabs[i].setPadding(0,0,0,0);
            ui.stretch(types,tabs[i],36);
        }
        if(wide)ui.grow(searchRow,types);else{gap(panel,8);panel.addView(types);}
        tools=box(false);tools.setMinimumHeight(d(34));
        tip=label("",12,ui.SUB,false);ui.one(tip);ui.grow(tools,tip);
        sort=ui.button("",ui.SEA,0,this::showOrder);sort.setPadding(d(4),0,0,0);
        ui.leading(sort,R.drawable.ui_sort,ui.SEA,15);
        tools.addView(sort,-2,d(40));panel.addView(tools);
        FrameLayout stack=new FrameLayout(this);stack.setBackground(ui.surface(17));stack.setClipToOutline(true);
        list=new ListView(this);list.setAdapter(adapter);list.setDivider(new ColorDrawable(ui.LINE));
        list.setDividerHeight(Math.max(1,d(1)/2));list.setVerticalScrollBarEnabled(false);
        list.setOnItemClickListener((p,v,i,id)->{ui.hideKeyboard(filter);inspect.accept(i);});
        list.setOnScrollListener(new AbsListView.OnScrollListener(){
            public void onScrollStateChanged(AbsListView v,int state){
                if(state==SCROLL_STATE_TOUCH_SCROLL&&filter.hasFocus())ui.hideKeyboard(filter);
            }
            public void onScroll(AbsListView v,int first,int count,int total){}
        });
        empty=label("",14,ui.SUB,false);empty.setGravity(Gravity.CENTER);
        empty.setPadding(d(14),0,d(14),0);empty.setLineSpacing(d(4),1);
        list.setEmptyView(empty);stack.addView(empty);stack.addView(list);ui.fill(panel,stack);
        footer=box(false);footer.setPadding(0,d(10),0,0);root.addView(footer);
        TextView open=ui.button(debug?"导入文件":"导入 SO 文件",ui.SEA,ui.CARD,this::pick);
        TextView local=ui.button("本机实测",WHITE,ui.PRIMARY,run);
        if(!debug||!ui.narrow)ui.leading(open,R.drawable.ui_file,ui.SEA,16);
        if(!debug||!ui.narrow)ui.leading(local,R.drawable.ui_play,WHITE,14);
        ui.stretch(footer,open,48);gap(footer,7);ui.stretch(footer,local,48);
        TextView sample=ui.button("请求样例",ui.AZURE,ui.CARD,example);
        if(debug){gap(footer,7);ui.stretch(footer,sample,48);}
        actions=new View[]{open,local,sample};
        if(ui.shortScreen)summary.setVisibility(View.GONE);
    }
    private void compact(){
        if(panel==null||available<=0)return;
        // A landscape keyboard may leave less than 120dp for the entire screen.
        header.setVisibility(available<d(185)&&panel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
        summary.setVisibility(available<d(550)?View.GONE:View.VISIBLE);
        footer.setVisibility(available<d(264)||panel.getVisibility()!=View.VISIBLE?View.GONE:View.VISIBLE);
        tools.setVisibility(available<d(230)?View.GONE:View.VISIBLE);
    }
    private ScrollView welcome(boolean debug,Runnable option,Runnable run,Runnable example){
        ScrollView sc=new ScrollView(this);sc.setVerticalScrollBarEnabled(false);
        LinearLayout intro=box(true);sc.addView(intro);gap(intro,13);
        LinearLayout hero=box(true);hero.setBackground(ui.hero());hero.setPadding(d(20),d(21),d(20),d(20));
        LinearLayout top=box(false);
        TextView tag=label(debug?"DEBUG   /   TRACE":"NATIVE   /   SO",12,MINT,true);
        tag.setLetterSpacing(.1f);ui.grow(top,tag);
        ImageView glyph=ui.icon(debug?R.drawable.ui_chain:R.drawable.ui_chip,MINT,9);
        glyph.setBackground(ui.bg(0x1d7bedc9,14));top.addView(glyph,d(44),d(44));hero.addView(top);
        gap(hero,17);hero.addView(label(debug?"应用调用链":"原生性能分析",24,WHITE,true));
        TextView desc=label(debug?"在一次任务内，对照函数输入、请求结果和线程资源消耗。":
            "按函数定位耗时热点，切换到时间线查看每次调用。",14,DIM,false);
        desc.setLineSpacing(d(3),1);gap(hero,7);hero.addView(desc);intro.addView(hero);
        gap(intro,22);intro.addView(label("选择数据来源",15,ui.INK,true));gap(intro,10);
        LinearLayout choices=box(true);choices.setBackground(ui.surface(18));
        choices.addView(choice(R.drawable.ui_pulse,"运行本机实测",debug?"运行自带 SO，查看线程 CPU、切换和缺页":"运行内置原生库，查看热点和调用时序",run));
        ui.divider(choices);
        choices.addView(choice(R.drawable.ui_file,debug?"打开联调报告":"打开 SO 报告",
                debug?"选择应用开发版导出的联调 CSV":"选择原生计时或 CPU 采样 CSV",this::pick));
        ui.divider(choices);
        choices.addView(choice(debug?R.drawable.ui_book:R.drawable.ui_chain,debug?"查看请求样例":"进入应用联调",
                debug?"已录制的桌面回环测试，不会在手机联网":"查看调用关系、请求和内核计数",debug?example:option));
        intro.addView(choices);gap(intro,13);
        TextView note=label("报告只在本机读取。系统流量统计不包含应用内部调用。",12,ui.SUB,false);
        note.setLineSpacing(d(3),1);intro.addView(note);return sc;
    }
    private View choice(int resource,String name,String desc,Runnable action){
        LinearLayout line=box(false);line.setPadding(d(13),d(15),d(12),d(15));
        boolean blue=resource==R.drawable.ui_chain||resource==R.drawable.ui_book;
        ImageView ic=ui.icon(resource,blue?ui.AZURE:ui.SEA,9);ic.setBackground(ui.bg(blue?ui.SKY:ui.PALE,12));
        line.addView(ic,d(38),d(38));gap(line,12);
        LinearLayout text=box(true);text.addView(label(name,15,ui.INK,true));gap(text,4);
        text.addView(label(desc,12,ui.SUB,false));ui.grow(line,text);gap(line,4);
        line.addView(ui.icon(R.drawable.ui_arrow,ui.SUB,0),d(17),d(17));
        ui.press(line,action);return line;
    }
    void controls(boolean loaded,boolean busy){
        this.busy=busy;
        save.setEnabled(loaded&&!busy);save.setAlpha(save.isEnabled()?1:.42f);
        for(View action:actions){action.setEnabled(!busy);action.setAlpha(busy?.6f:1);}
        welcome.setVisibility(loaded?View.GONE:View.VISIBLE);panel.setVisibility(loaded?View.VISIBLE:View.GONE);
        // On the welcome page the three source rows already provide all actions.
        if(available>0)compact();else if(!loaded)footer.setVisibility(View.GONE);
    }
    void describe(int selected,String name,String count,String[] captions,int[] values,String info,String order){
        for(int i=0;i<tabs.length;i++)ui.selected(tabs[i],i==selected);
        title.setText(name);stamp.setText(count);
        for(int i=0;i<4;i++){
            fields[i].setText(ui.narrow&&captions[i].length()==4?captions[i].substring(0,2):captions[i]);figures[i].setText(values[i]<0?"—":Integer.toString(values[i]));
            figures[i].setTextColor(i==3&&values[i]>0?0xffffaaa3:WHITE);
        }
        tip.setText(info);tip.setContentDescription(info);
        sort.setVisibility(order==null?View.GONE:View.VISIBLE);sort.setText(order);
    }
    void tabTitle(int index,String name){tabs[index].setText(name);}
    void orderMenu(String[] choices,int current,IntConsumer apply){
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("排序方式")
            .setSingleChoiceItems(choices,current,(popup,which)->{popup.dismiss();apply.accept(which);})
            .setNegativeButton("取消",null).create();
        dialog.getWindow().setBackgroundDrawable(new InsetDrawable(ui.bg(ui.CARD,22),d(14)));
        dialog.show();
    }
    class Cell extends LinearLayout {
        final TextView badge,main,amount,meta,sub;
        final View track,bar;
        final LinearLayout grid;
        final TextView[] value=new TextView[4];
        Cell(){
            super(ReportScreen.this);setOrientation(VERTICAL);setPadding(d(14),d(13),d(14),d(13));
            LinearLayout row=box(false);addView(row);
            badge=label("",11,ui.SEA,true);badge.setGravity(Gravity.CENTER);
            badge.setPadding(d(6),d(3),d(6),d(3));row.addView(badge);gap(row,8);
            main=label("",15,ui.INK,true);ui.one(main);ui.grow(row,main);gap(row,5);
            amount=label("",13,ui.INK,true);amount.setMaxWidth(d(ui.narrow?88:116));ui.one(amount);row.addView(amount);
            meta=label("",12,ui.SUB,false);meta.setPadding(0,d(6),0,0);ui.one(meta);addView(meta);
            sub=label("",12,ui.SUB,false);sub.setPadding(0,d(5),0,0);ui.one(sub);addView(sub);
            LinearLayout meter=box(false);meter.setBackground(ui.bg(ui.SOFT,3));track=meter;
            bar=new View(ReportScreen.this);bar.setBackground(ui.bg(ui.SEA,3));meter.addView(bar,new LinearLayout.LayoutParams(0,-1,1));
            LayoutParams params=new LayoutParams(-1,d(4));params.topMargin=d(9);addView(meter,params);
            grid=box(false);grid.setPadding(0,d(8),0,0);addView(grid);
            String[] names={"用户 µs","内核 µs","切换 主/被","缺页 次/主"};
            for(int i=0;i<4;i++){
                LinearLayout col=box(true);
                TextView heading=label(names[i],11,ui.SUB,false);ui.fit(heading,9,11);
                col.addView(heading,-1,d(17));value[i]=label("",14,ui.INK,true);ui.fit(value[i],10,14);
                col.addView(value[i],-1,d(21));ui.grow(grid,col);
            }
        }
        void bind(String index,String name,String time,boolean error,String info,String status){
            badge.setText(index);badge.setBackground(ui.bg(error?ui.PINK:ui.PALE,7));
            badge.setTextColor(error?ui.RED:ui.SEA);
            main.setText(name);amount.setText(time);amount.setTextColor(error?ui.RED:ui.INK);
            meta.setVisibility(info.isEmpty()?GONE:VISIBLE);meta.setText(info);
            sub.setVisibility(status.isEmpty()?GONE:VISIBLE);sub.setText(status);
            sub.setTextColor(error?ui.RED:ui.SUB);
            track.setVisibility(GONE);grid.setVisibility(GONE);
        }
        void meter(long n,long max,boolean error){
            if(max<=0)return;
            track.setVisibility(VISIBLE);((LinearLayout)track).setWeightSum(1);
            bar.setBackground(ui.bg(error?ui.RED:ui.SEA,3));
            bar.setLayoutParams(new LinearLayout.LayoutParams(0,-1,Math.min(1,n/(float)max)));
        }
    }
}
