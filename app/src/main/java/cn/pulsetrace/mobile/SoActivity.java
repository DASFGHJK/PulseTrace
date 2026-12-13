package cn.pulsetrace.mobile;

import android.content.Intent;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.pulsetrace.mobile.NativeReport.*;

public final class SoActivity extends ReportScreen {
    private static native String captureDemo();
    private NativeReport report;
    private String source="未加载";
    private boolean events=false,busy=false;
    private int sort;
    private static final String[] ORDER={"累计耗时","调用次数","P95 耗时","错误次数"};
    private final Rows adapter=new Rows();
    private List<Event> visible=Collections.emptyList();
    private List<Group> stats=Collections.emptyList();

    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        create(false,new String[]{"函数热点","调用时间线"},adapter,this::inspect,
            ()->startActivity(new Intent(this,DebugActivity.class)
                .putExtra("private",getIntent().getBooleanExtra("private",false))),
            ()->read(null),()->{});
        Object kept=getLastNonConfigurationInstance();
        if(kept instanceof Object[]){
            Object[] v=(Object[])kept;report=(NativeReport)v[0];source=(String)v[1];
            events=(boolean)v[2];sort=(int)v[4];filter.setText((String)v[3]);
        }
        refresh();
    }
    @Override public Object onRetainNonConfigurationInstance(){
        return new Object[]{report,source,events,filter.getText().toString(),sort};
    }
    void selectTab(int pos){events=pos==1;refresh();}
    void showOrder(){orderMenu(ORDER,sort,i->{sort=i;refresh();});}
    void controls(){controls(report!=null,busy);}
    long metric(Group g){
        if(report.sampled||sort==1)return g.count;
        if(sort==2)return g.p95;
        if(sort==3)return g.errors;
        return g.duration;
    }
    void refresh(){
        controls();if(report==null)return;
        boolean sampled=report.sampled;
        tabTitle(1,sampled?"采样时间线":"调用时间线");
        String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
        Set<String> libs=new HashSet<>();Set<Long> tids=new HashSet<>();
        visible=new ArrayList<>();int errors=0;
        for(Event e:report.entries)if(e.match(q)){
            visible.add(e);tids.add(e.tid);libs.add(e.lib);if(e.status.equals("error"))errors++;
        }
        stats=report.groups(visible);
        if(!sampled&&sort!=0)stats.sort(Comparator.comparingLong(this::metric).reversed());
        describe(events?1:0,source,visible.size()+" / "+report.entries.size()+(sampled?" 样本":" 调用"),
            new String[]{"原生库","函数","线程","错误"},new int[]{libs.size(),stats.size(),tids.size(),sampled?-1:errors},
            sampled?"采样命中，不代表调用次数":events?"按开始时间排列 · 点按查看详情":"条长相对当前最大值",
            events||sampled?null:ORDER[sort]);
        empty.setText("没有匹配的函数或线程");adapter.notifyDataSetChanged();list.setSelection(0);
    }
    void inspect(int i){
        Skin.Detail detail;String title;
        if(events){
            Event e=visible.get(i);title=e.symbol;
            detail=ui.new Detail(title).note(e.lib).item("原生线程",""+e.tid).item("相对起点",e.start+" µs");
            if(e.sampled)detail.note("CPU 采样命中，没有单次调用的时长信息。");
            else detail.item("经过时间",e.duration+" µs").item("线程 CPU",e.cpu+" µs")
                .item("状态",e.status.equals("error")?"失败":"成功");
        }else{
            Group g=stats.get(i);title=g.symbol;detail=ui.new Detail(title).note(g.lib);
            if(report.sampled)detail.item("采样命中",g.count+" 次");
            else detail.item("调用次数",""+g.count).item("失败次数",""+g.errors)
                .item("累计耗时",g.duration+" µs").item("累计 CPU",g.cpu+" µs")
                .item("P95 耗时",g.p95+" µs").item("最大耗时",g.max+" µs")
                .note("耗时包含子调用，不能相加作为总时长。");
        }
        detail.action("筛选此函数",()->{events=true;filter.setText(title);}).show();
    }
    void save(){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("text/csv").putExtra(Intent.EXTRA_TITLE,"PulseTrace-SO.csv");
        try{startActivityForResult(i,SAVE);}catch(RuntimeException e){notice("保存位置不可用");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if(result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(code==OPEN)read(uri);
        if(code==SAVE && report!=null){
            NativeReport current=report;busy=true;controls();
            new Thread(()->{
                boolean success=false;
                try(Writer out=new BufferedWriter(new OutputStreamWriter(getContentResolver()
                        .openOutputStream(uri,"wt"),StandardCharsets.UTF_8))){
                    current.write(out);success=true;
                }catch(IOException|RuntimeException e){success=false;}
                String msg=success?"已导出本次 SO 文件（全部记录）":"写入失败";
                runOnUiThread(()->{busy=false;controls();notice(msg);});
            },"so-write").start();
        }
    }
    void read(Uri uri) {
        if(busy)return;
        busy=true;controls();
        new Thread(()->{
            try{
                NativeReport result;
                if(uri==null){
                    System.loadLibrary("pulse_demo");String csv=captureDemo();
                    if(csv==null)throw new IOException("自测失败");
                    result=NativeReport.load(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
                }else try(InputStream in=getContentResolver().openInputStream(uri)){
                    result=NativeReport.load(in);
                }
                runOnUiThread(()->{
                    if(isDestroyed())return;
                    report=result;source=uri==null?"本机实测":result.sampled?"CPU 采样":"文件导入";
                    events=false;sort=0;busy=false;filter.setText("");
                });
            }catch(IOException|LinkageError|RuntimeException e){
                runOnUiThread(()->{busy=false;controls();notice(uri==null?"原生库自测不可用":"导入失败，请检查 SO CSV 格式与文件大小");});
            }
        },"so-load").start();
    }
    final class Rows extends BaseAdapter {
        public int getCount(){return events?visible.size():stats.size();}
        public Object getItem(int i){return events?visible.get(i):stats.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            Cell c=old==null?new Cell():(Cell)old;
            if(events){
                Event e=visible.get(i);boolean error=e.status.equals("error");
                c.bind(e.sampled?"采样":error?"失败":"调用",e.symbol,e.sampled?"+"+us(e.start):us(e.duration),
                    error,e.lib+"   ·   TID "+e.tid,e.sampled?"":"起点 +"+us(e.start)+"     CPU "+us(e.cpu));
            }else{
                Group g=stats.get(i);boolean error=g.errors>0;
                String amount=report.sampled?g.count+" 命中":sort==1?g.count+" 次":sort==3?g.errors+" 错误":us(metric(g));
                String detail=report.sampled?"":g.count+" 次调用    P95  "+us(g.p95)+"    "+g.errors+" 次错误";
                c.bind(String.format(Locale.ROOT,"%02d",i+1),g.symbol,amount,error,g.lib,detail);
                c.meter(metric(g),metric(stats.get(0)),error);
            }
            return c;
        }
    }
}
