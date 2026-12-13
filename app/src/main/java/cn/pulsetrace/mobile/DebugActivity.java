package cn.pulsetrace.mobile;

import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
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
    private int sort;
    private static final int[] COLUMNS={3,22,21,23,24,25,26,4};
    private static final String[] ORDER={"时间顺序","内核 CPU","用户 CPU","主动切换","被动切换","次缺页","主缺页","总耗时"};
    private final String[] labels={"全部","内核","原生","请求","失败"};
    private static String abi(){
        if(Build.SUPPORTED_ABIS.length==0)return "other";
        String first=Build.SUPPORTED_ABIS[0];
        return Arrays.asList("armeabi-v7a","arm64-v8a","x86","x86_64","riscv64").contains(first)?first:"other";
    }
    private String device(){return "API "+Build.VERSION.SDK_INT+" · "+abi();}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        create(true,labels,adapter,i->inspect(visible.get(i)),this::environment,()->load(null,false),()->load(null,true));
        Object kept=getLastNonConfigurationInstance();
        if(kept instanceof Object[]){
            Object[] v=(Object[])kept;report=(Report)v[0];source=(String)v[1];tab=(int)v[2];rootId=(int)v[3];
            sort=(int)v[5];filter.setText((String)v[4]);
        }
        refresh();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        return new Object[]{report,source,tab,rootId,filter.getText().toString(),sort};
    }
    void selectTab(int i){tab=i;if(i==0)rootId=0;refresh();}
    void showOrder(){orderMenu(ORDER,sort,i->{sort=i;refresh();});}
    private void controls(){controls(report!=null,busy);}
    private void environment(){
        Skin.Detail details=ui.new Detail("环境对比").item("本机",device())
            .item("支持架构",String.join(" / ",Build.SUPPORTED_ABIS)).item("流迹版本","1.3.0");
        if(report!=null){
            details.group("当前报告").item("记录来源",source).item("记录版本",report.version)
                .item("线程计数",report.rows.stream().filter(r->r.hasKernel).count()+" 条");
            if(report.api==0)details.note("桌面程序记录，不代表手机联网。");
            else details.item("记录环境","API "+report.api+" · "+report.abi)
                .note("API "+(Build.VERSION.SDK_INT==report.api?"相同":"不同")+
                    "  ·  "+(Arrays.asList(Build.SUPPORTED_ABIS).contains(report.abi)?"本机支持该 ABI":"本机未列出该 ABI"));
        }
        details.note("不同设备的耗时不宜直接比较。查看报告不会加载其中的库。").show();
    }
    private boolean match(Row r,String q){
        if(rootId!=0&&report.root(r)!=rootId)return false;
        if((tab==1&&!r.hasKernel)||(tab==2&&!r.kind.equals("native"))||(tab==3&&!r.kind.equals("http"))||(tab==4&&!r.error))return false;
        if(q.isEmpty())return true;
        if(q.startsWith("#"))return q.equals("#"+r.id);
        return (r.label+" "+r.value(7)+" "+r.value(15)+" "+r.value(12)+" "+r.status).toLowerCase(Locale.ROOT).contains(q);
    }
    private long metric(Row row){
        if(sort==7)return row.duration;
        return Long.parseLong(row.v[COLUMNS[sort]]);
    }
    void refresh(){
        controls();visible.clear();if(report==null)return;
        String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
        int calls=0,requests=0,errors=0,kernel=0;
        for(Row r:report.rows){
            if(r.kind.equals("native"))calls++;
            if(r.kind.equals("http"))requests++;
            if(r.error)errors++;
            if(r.hasKernel)kernel++;
            if(match(r,q))visible.add(r);
        }
        if(tab==1&&sort!=0)visible.sort(Comparator.comparingLong(this::metric).reversed());
        String info=tab==1?"同线程增量，父子不可累加":source.equals("本机实测")?"空输入触发两层错误，外层已处理":
                source.equals("回环样例")?"桌面回环测试 · 非本机流量":"按时间排列 · 点按查看详情";
        describe(tab,source+"  ·  全表",visible.size()+" / "+report.rows.size()+" 条",
                new String[]{"原生调用","内核计数","请求","失败"},new int[]{calls,kernel,requests,errors},
                rootId==0?info:"关联任务 #"+rootId+"  ·  点「全部」退出",tab==1?ORDER[sort]:null);
        empty.setText(tab==1&&kernel==0?"此文件没有线程内核计数。\n未采到的指标不会显示成 0。":"没有匹配的事件");
        adapter.notifyDataSetChanged();list.setSelection(0);
    }
    private String bytes(Row r,int column){return r.v[column].isEmpty()?"未知":r.value(column)+" B";}
    private void inspect(Row r){
        boolean nativeCall=r.kind.equals("native");
        Skin.Detail detail=ui.new Detail("#"+r.id+"  "+r.label)
            .note("任务 #"+report.root(r)+(r.parent>0?"   上级 #"+r.parent:"   根节点")+"   ·   "+(r.error?"失败":"成功"))
            .item("相对起点","+"+r.start+" µs").item("经过时间",r.duration+" µs")
            .item(nativeCall?"原生线程":"Java 线程",r.value(6));
        if(r.hasKernel)detail.group("内核计数 · 当前线程").item("用户态 CPU",r.value(21)+" µs")
            .item("内核态 CPU",r.value(22)+" µs").item("上下文切换",r.value(23)+" 主动  /  "+r.value(24)+" 被动")
            .item("缺页",r.value(25)+" 次缺页  /  "+r.value(26)+" 主缺页");
        if(nativeCall)detail.group("原生调用").item("库名",r.value(7)).item("线程 CPU",r.value(5)+" µs")
            .item("输入",r.value(10)+" 项  ·  "+bytes(r,11)).item("结果",r.value(13)+" 项  ·  "+bytes(r,14))
            .item("返回码",r.value(12));
        if(r.kind.equals("http"))detail.group(r.value(15)+"  "+r.value(16)+"  ·  "+r.value(17))
            .item("发送",bytes(r,11)).item("接收",bytes(r,14))
            .item("响应状态",r.value(12).equals("0")?"未记录":r.value(12)).note("应用记录的字节数不含协议开销。");
        detail.action("查看关联链",()->{rootId=report.root(r);tab=0;filter.setText("");}).show();
    }
    private void load(Uri uri,boolean example){
        if(busy)return;
        busy=true;controls();
        new Thread(()->{
            try{
                Report data;
                if(uri==null&&!example){
                    System.loadLibrary("pulse_demo");
                    PulseDebug sdk=new PulseDebug(Build.VERSION.SDK_INT,abi(),"1.3.0");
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
                    tab=uri==null&&!example&&data.rows.stream().anyMatch(r->r.hasKernel)?1:0;sort=0;rootId=0;busy=false;ui.hideKeyboard(filter);filter.setText("");
                });
            }catch(IOException|LinkageError|RuntimeException e){
                runOnUiThread(()->{busy=false;controls();notice(uri==null?"测试数据加载失败":"导入失败：请检查联调 CSV 的字段、大小和调用关系");});
            }
        },"debug-load").start();
    }
    void save(){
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
            Cell c=old==null?new Cell():(Cell)old;
            Row r=getItem(i);int depth=report.depth(r);
            boolean http=r.kind.equals("http"),call=r.kind.equals("native");
            String name=r.label;
            if(tab==0&&depth>0)name="      ".substring(0,2*Math.min(depth-1,3))+"↳  "+name;
            String info=(http?r.value(15):call?r.value(7):"任务")+"   ·   起点 +"+us(r.start);
            String status=r.error?"失败":"成功";
            if(http)status+="  "+(r.value(12).equals("0")?"未响应":r.value(12))+"     ↑ "+bytes(r,11)+"     ↓ "+bytes(r,14);
            if(call)status+="  "+r.value(12)+"    输入 "+r.value(10)+" 项    结果 "+r.value(13)+" 项";
            c.bind("#"+r.id+(tab==1&&r.error?" 失败":""),name,us(r.duration),r.error,tab==1?"":info,tab==1?"":status);
            if(tab==1){
                c.grid.setVisibility(View.VISIBLE);
                for(int j=0;j<4;j++){
                    int col=j<2?21+j:j==2?23:25;
                    c.value[j].setText(j<2?r.value(col):r.value(col)+" / "+r.value(col+1));
                    boolean key=(j==0&&sort==2)||(j==1&&sort==1)||(j==2&&(sort==3||sort==4))||(j==3&&(sort==5||sort==6));
                    c.value[j].setTextColor(key?ui.SEA:ui.INK);
                }
                c.value[2].setContentDescription("主动切换 "+r.value(23)+"，被动切换 "+r.value(24));
                c.value[3].setContentDescription("次缺页 "+r.value(25)+"，主缺页 "+r.value(26));
                c.badge.setContentDescription("事件 "+r.id+(r.error?" 失败":" 成功"));
            }else c.badge.setContentDescription(null);
            return c;
        }
    }
}
