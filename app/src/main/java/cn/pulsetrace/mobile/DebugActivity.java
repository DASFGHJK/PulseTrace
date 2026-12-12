package cn.pulsetrace.mobile;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.pulsetrace.mobile.Visuals.*;
import cn.pulsetrace.mobile.PulseDebug.Report;
import cn.pulsetrace.mobile.PulseDebug.Row;

public final class DebugActivity extends ReportScreen {
    private static native String nativeWorkflow();
    private Report report;
    private String source="未加载";
    private int tab,rootId;
    private boolean busy;
    private final List<Row> visible=new ArrayList<>();
    private final Rows adapter=new Rows();
    private final TextView[] tabs=new TextView[5];
    private TextView headline,subtitle,empty,save,open,local,sample;
    private EditText filter;
    private ListView list;
    private final String[] labels={"全部","内核","原生","请求","失败"};
    private static String abi(){
        if(Build.SUPPORTED_ABIS.length==0)return "other";
        String first=Build.SUPPORTED_ABIS[0];
        return Arrays.asList("armeabi-v7a","arm64-v8a","x86","x86_64","riscv64").contains(first)?first:"other";
    }
    private String device(){return "API "+Build.VERSION.SDK_INT+" · "+abi();}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=reportRoot(),top=box(false);
        top.addView(button("‹ 返回",this::finish),-2,d(40));gap(top,10);
        stretch(top,label("应用联调",20,INK,true),40);
        top.addView(button("环境",this::environment),-2,d(40));gap(top,6);
        save=button("导出",this::save);top.addView(save,-2,d(40));
        root.addView(top);gap(root,10);
        LinearLayout card=box(true);card.setBackground(bg(DEEP,17));
        card.setPadding(d(14),d(12),d(14),d(12));
        headline=label("",16,MINT,true);subtitle=label("",13,WHITE,false);
        subtitle.setLineSpacing(d(2),1);card.addView(headline);gap(card,5);card.addView(subtitle);
        root.addView(card);gap(root,10);
        filter=new EditText(this);filter.setSingleLine();filter.setHint("搜索函数、库名、方法、状态码或 #编号");
        filter.setHintTextColor(SUB);filter.setTextColor(INK);filter.setTextSize(14);
        filter.setPadding(d(12),0,d(10),0);filter.setBackground(bg(WHITE,12));filter.setSaveEnabled(false);
        filter.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(filter,-1,d(44));gap(root,8);
        LinearLayout types=box(false);
        for(int i=0;i<tabs.length;i++){
            final int idx=i;
            tabs[i]=button(labels[i],()->{tab=idx;if(idx==0)rootId=0;refresh();});
            tabs[i].setPadding(0,0,0,0);
            if(i>0)gap(types,5);stretch(types,tabs[i],39);
        }
        root.addView(types);gap(root,8);
        FrameLayout panel=new FrameLayout(this);panel.setBackground(bg(WHITE,16));
        list=new ListView(this);list.setAdapter(adapter);list.setDivider(new ColorDrawable(SOFT));
        list.setDividerHeight(1);list.setOnItemClickListener((p,v,i,l)->inspect(visible.get(i)));
        empty=label("",14,SUB,false);empty.setGravity(Gravity.CENTER);
        empty.setLineSpacing(d(4),1);empty.setPadding(d(14),0,d(14),0);
        list.setEmptyView(empty);panel.addView(empty);panel.addView(list);
        root.addView(panel,new LinearLayout.LayoutParams(-1,0,1));gap(root,10);
        LinearLayout buttons=box(false);
        open=button("导入文件",this::pick);
        local=button("本机实测",()->load(null,false));
        local.setTextColor(WHITE);local.setBackground(bg(SEA,13));
        sample=button("请求样例",()->load(null,true));
        stretch(buttons,open,48);gap(buttons,6);stretch(buttons,local,48);gap(buttons,6);
        stretch(buttons,sample,48);root.addView(buttons);
        boolean compact=getResources().getConfiguration().screenHeightDp<520;
        if(compact)card.setVisibility(View.GONE);
        filter.setOnFocusChangeListener((v,focused)->{
            if(!compact)card.setVisibility(focused?View.GONE:View.VISIBLE);
        });
        filter.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int n,int a){}
            public void onTextChanged(CharSequence s,int start,int n,int a){}
            public void afterTextChanged(Editable s){refresh();}
        });
        Object kept=getLastNonConfigurationInstance();
        if(kept instanceof Object[]){
            Object[] v=(Object[])kept;report=(Report)v[0];source=(String)v[1];tab=(int)v[2];rootId=(int)v[3];
            filter.setText((String)v[4]);
        }
        refresh();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        return new Object[]{report,source,tab,rootId,filter.getText().toString()};
    }
    private void controls(){
        save.setEnabled(report!=null&&!busy);save.setAlpha(save.isEnabled()?1:.4f);
        open.setEnabled(!busy);local.setEnabled(!busy);sample.setEnabled(!busy);
    }
    private void environment(){
        String info="本机  "+device()+"\n系统支持  "+String.join(" / ",Build.SUPPORTED_ABIS)+
                "\n流迹  1.2.0  ·  最低 API 29";
        if(report!=null){
            info+="\n\n记录来源  "+source+"\n记录版本  "+report.version+
                "\n线程内核计数  "+report.rows.stream().filter(r->r.hasKernel).count()+" 条";
            if(report.api==0)info+="\n桌面程序记录，不代表手机联网。";
            else info+="\n记录环境  API "+report.api+" · "+report.abi+
                "\nAPI "+(Build.VERSION.SDK_INT==report.api?"相同":"不同")+
                "  ·  "+(Arrays.asList(Build.SUPPORTED_ABIS).contains(report.abi)?"本机支持该 ABI":"本机未列出该 ABI");
        }
        new AlertDialog.Builder(this).setTitle("环境对比").setMessage(info+
            "\n\n不同设备的耗时不宜直接比较。读取报告不需要加载报告中的库。")
            .setPositiveButton("关闭",null).show();
    }
    private boolean match(Row r,String q){
        if(rootId!=0&&report.root(r)!=rootId)return false;
        if((tab==1&&!r.hasKernel)||(tab==2&&!r.kind.equals("native"))||(tab==3&&!r.kind.equals("http"))||(tab==4&&!r.error))return false;
        if(q.isEmpty())return true;
        if(q.startsWith("#"))return q.equals("#"+r.id);
        return (r.label+" "+r.value(7)+" "+r.value(15)+" "+r.value(12)+" "+r.status).toLowerCase(Locale.ROOT).contains(q);
    }
    private void refresh(){
        controls();visible.clear();
        for(int i=0;i<tabs.length;i++){
            tabs[i].setTextColor(i==tab?WHITE:SUB);tabs[i].setBackground(bg(i==tab?DEEP:SOFT,11));
        }
        if(report==null){
            headline.setText("当前线程 · 内核资源计数");
            subtitle.setText(device()+"\n本机实测运行自带 SO，无需 Root 或注入。");
            empty.setText("点「本机实测」查看 CPU、切换和缺页。\n点「请求样例」查看回环测试记录。\n也可导入开发版导出的联调 CSV。");
        }else{
            String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
            int calls=0,requests=0,errors=0,kernel=0;
            for(Row r:report.rows){
                if(r.kind.equals("native"))calls++;
                if(r.kind.equals("http"))requests++;
                if(r.error)errors++;
                if(r.hasKernel)kernel++;
                if(match(r,q))visible.add(r);
            }
            headline.setText(source+(tab==1?"  ·  内核计数":"")+"  ·  "+visible.size()+" / "+report.rows.size()+" 条");
            subtitle.setText("全表  "+calls+" 次原生调用    "+requests+" 次请求    "+errors+" 条失败\n"+
                (rootId!=0?"任务 #"+rootId+" 的关联事件 · 点「全部」退出":
                 tab==1&&kernel>0?"当前线程的区间增量，含子调用，不可累加。":
                 source.equals("本机实测")?"空输入触发两层错误，外层已处理。":
                 source.equals("回环样例")?"桌面实测记录，非本机流量。":"点事件查看详情与关联任务。"));
            empty.setText(tab==1&&kernel==0?"此文件没有线程内核计数。\n未采到的指标不会显示成 0。":"没有匹配的事件");
        }
        adapter.notifyDataSetChanged();list.setSelection(0);
    }
    private String bytes(Row r,int column){return r.v[column].isEmpty()?"未知":r.value(column)+" B";}
    private void inspect(Row r){
        boolean nativeCall=r.kind.equals("native");
        String details="任务 #"+report.root(r)+(r.parent>0?"   上级 #"+r.parent:"   根节点")+
            "\n起点 +"+r.start+" µs   耗时 "+r.duration+" µs\n"+
            (nativeCall?"原生 TID ":"Java 线程 ")+r.value(6)+"  ·  "+(r.error?"失败":"成功");
        if(nativeCall)details+="\n\n"+r.value(7)+"\n线程 CPU "+r.value(5)+" µs\n输入项 "+r.value(10)+"  ·  "+bytes(r,11)+
            "\n结果项 "+r.value(13)+"  ·  "+bytes(r,14)+"\n返回码 "+r.value(12);
        if(r.hasKernel)details+="\n\n内核计数 · 当前线程\n用户态 "+r.value(21)+" µs    内核态 "+r.value(22)+" µs"+
            "\n主动切换 "+r.value(23)+"    被动切换 "+r.value(24)+
            "\n次缺页 "+r.value(25)+"    主缺页 "+r.value(26);
        if(r.kind.equals("http"))details+="\n\n"+r.value(15)+"  "+r.value(16)+"  ·  "+r.value(17)+
            "\n↑ 发送 "+bytes(r,11)+"\n↓ 接收 "+bytes(r,14)+
            "\n响应状态 "+(r.value(12).equals("0")?"未记录":r.value(12))+"\n字节数由应用记录，不含协议开销。";
        new AlertDialog.Builder(this).setTitle("#"+r.id+"  "+r.label).setMessage(details)
            .setPositiveButton("关闭",null)
            .setNeutralButton("查看关联链",(dlg,w)->{rootId=report.root(r);tab=0;filter.clearFocus();filter.setText("");refresh();})
            .show();
    }
    private void load(Uri uri,boolean example){
        busy=true;controls();
        new Thread(()->{
            try{
                Report data;
                if(uri==null&&!example){
                    System.loadLibrary("pulse_demo");
                    PulseDebug sdk=new PulseDebug(Build.VERSION.SDK_INT,abi(),"1.2.0");
                    try(PulseDebug.Span task=sdk.task(null,PulseDebug.Action.COMPUTE)){
                        sdk.nativeBlock(task,DebugActivity::nativeWorkflow);
                    }
                    data=sdk.finish();
                }else try(InputStream in=example?getResources().openRawResource(R.raw.debug_example):
                              getContentResolver().openInputStream(uri)){
                    data=PulseDebug.read(in);
                }
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    report=data;source=example?"回环样例":uri==null?"本机实测":"文件导入";
                    tab=uri==null&&!example&&data.rows.stream().anyMatch(r->r.hasKernel)?1:0;rootId=0;busy=false;filter.clearFocus();filter.setText("");refresh();
                });
            }catch(IOException|LinkageError|RuntimeException e){
                runOnUiThread(()->{busy=false;controls();notice(uri==null?"测试数据加载失败":"导入失败：请检查联调 CSV 的字段、大小和调用关系");});
            }
        },"debug-load").start();
    }
    private void save(){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv").putExtra(Intent.EXTRA_TITLE,"PulseTrace-Debug.csv");
        try{startActivityForResult(i,SAVE);}catch(RuntimeException e){notice("保存位置不可用");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(code==OPEN)load(uri,false);
        if(code!=SAVE||report==null)return;
        Report current=report;busy=true;controls();
        new Thread(()->{
            boolean ok;
            try(Writer out=new BufferedWriter(new OutputStreamWriter(getContentResolver()
                    .openOutputStream(uri,"wt"),StandardCharsets.UTF_8))){
                current.write(out);ok=true;
            }catch(IOException|RuntimeException e){ok=false;}
            String msg=ok?"已导出完整调用链（含未筛选记录）":"写入失败";
            runOnUiThread(()->{busy=false;controls();notice(msg);});
        },"debug-write").start();
    }
    final class Rows extends BaseAdapter {
        public int getCount(){return visible.size();}
        public Row getItem(int i){return visible.get(i);}
        public long getItemId(int i){return getItem(i).id;}
        public View getView(int i,View old,ViewGroup parent){
            LinearLayout line=(LinearLayout)old;
            if(line==null){
                line=box(true);
                for(int j=0;j<3;j++){
                    TextView v=label("",j==0?15:12,j==0?INK:SUB,j==0);
                    v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
                    if(j>0)v.setPadding(0,d(4),0,0);line.addView(v);
                }
            }
            Row r=getItem(i);int depth=report.depth(r);
            line.setPadding(d(13+Math.min(depth,4)*9),d(11),d(8),d(11));
            TextView title=(TextView)line.getChildAt(0),meta=(TextView)line.getChildAt(1),detail=(TextView)line.getChildAt(2);
            title.setText((depth>0?"↳  ":"")+"#"+r.id+"  "+r.label);
            boolean http=r.kind.equals("http"),call=r.kind.equals("native");
            meta.setText((http?r.value(15):call?r.value(7):"任务")+"  ·  +"+us(r.start)+"  ·  "+us(r.duration));
            String state=r.error?"失败":"成功";
            if(http)state+="  "+(r.value(12).equals("0")?"未响应":r.value(12))+"    ↑ "+bytes(r,11)+"    ↓ "+bytes(r,14);
            if(call)state+="  "+r.value(12)+"    输入 "+r.value(10)+" 项    结果 "+r.value(13)+" 项";
            if(tab==1){
                meta.setText("用户态 "+r.value(21)+" µs   内核态 "+r.value(22)+" µs   耗时 "+us(r.duration));
                state="切换 "+r.value(23)+" 主动 / "+r.value(24)+" 被动    次缺页 "+r.value(25)+"    主缺页 "+r.value(26);
            }
            detail.setText(state);detail.setTextColor(r.error?RED:SEA);
            return line;
        }
    }
}
