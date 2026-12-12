package cn.pulsetrace.mobile;

import android.app.*;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static cn.pulsetrace.mobile.Visuals.*;
import static cn.pulsetrace.mobile.NativeReport.*;

public final class SoActivity extends Activity {
    private static final int OPEN=71, SAVE=72;
    private static native String captureDemo();
    private NativeReport report;
    private String source="未加载";
    private boolean events=false,busy=false;
    private TextView headline,subtitle,hot,time,save,load,demo,empty;
    private EditText filter;
    private ListView list;
    private final Rows adapter=new Rows();
    private List<Event> visible=Collections.emptyList();
    private List<Group> stats=Collections.emptyList();

    int d(int px){return dp(this,px);}
    LinearLayout box(boolean vertical){
        LinearLayout b=new LinearLayout(this);
        b.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);return b;
    }
    TextView label(String text,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(text);v.setTextColor(color);
        v.setTextSize(sp);v.setIncludeFontPadding(false);
        v.setTypeface(bold?Typeface.DEFAULT_BOLD:Typeface.DEFAULT);return v;
    }
    GradientDrawable bg(int color,int radius) {
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(d(radius));return b;
    }
    TextView button(String title,Runnable fn){
        TextView v=label(title,14,SEA,true);v.setBackground(bg(WHITE,12));v.setGravity(Gravity.CENTER);
        v.setFocusable(true);v.setPadding(d(7),0,d(7),0);v.setOnClickListener(z->fn.run());return v;
    }
    void stretch(LinearLayout row,View v,int height){
        row.addView(v,new LinearLayout.LayoutParams(0,d(height),1));
    }
    void gap(LinearLayout l,int n){l.addView(new Space(this),d(n),d(n));}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(getIntent().getBooleanExtra("private",false)) getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        LinearLayout root=box(true);root.setBackgroundColor(PAPER);root.setGravity(Gravity.TOP);
        if(Build.VERSION.SDK_INT>=30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,w)->{
                android.graphics.Insets i=w.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(d(16)+i.left,i.top+d(12),d(16)+i.right,i.bottom+d(12));return w;
            });
        } else root.setPadding(d(16),d(12),d(16),d(12));
        setContentView(root);
        LinearLayout top=box(false);top.addView(button("‹ 返回",this::finish),-2,d(40));gap(top,12);
        stretch(top,label("SO 活动",22,INK,true),40);
        save=button("导出 CSV",this::save);top.addView(save,-2,d(40));root.addView(top);gap(root,12);
        LinearLayout card=box(true);card.setBackground(bg(DEEP,18));card.setPadding(d(16),d(16),d(16),d(16));
        headline=label("",16,MINT,true);subtitle=label("",13,WHITE,false);
        subtitle.setLineSpacing(d(3),1);card.addView(headline);gap(card,8);card.addView(subtitle);root.addView(card);
        gap(root,12);
        filter=new EditText(this);filter.setSingleLine();filter.setHint("筛选库名、函数或线程 ID");
        filter.setHintTextColor(SUB);filter.setTextColor(INK);filter.setTextSize(14);
        filter.setPadding(d(14),0,d(12),0);filter.setBackground(bg(WHITE,12));filter.setSaveEnabled(false);
        filter.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(filter,-1,d(46));gap(root,10);
        LinearLayout mode=box(false);
        hot=button("函数热点",()->{events=false;refresh();});
        time=button("调用时间线",()->{events=true;refresh();});
        stretch(mode,hot,40);gap(mode,6);stretch(mode,time,40);root.addView(mode);gap(root,10);
        FrameLayout stack=new FrameLayout(this);stack.setBackground(bg(WHITE,16));
        list=new ListView(this);list.setAdapter(adapter);list.setDivider(new ColorDrawable(SOFT));
        list.setDividerHeight(1);list.setPadding(d(13),0,d(13),0);list.setOnItemClickListener((p,v,i,l)->inspect(i));
        empty=label("",14,SUB,false);empty.setGravity(Gravity.CENTER);
        empty.setPadding(d(15),0,d(15),0);empty.setLineSpacing(d(4),1);
        list.setEmptyView(empty);stack.addView(empty);stack.addView(list);
        root.addView(stack,new LinearLayout.LayoutParams(-1,0,1));gap(root,12);
        LinearLayout buttons=box(false);
        load=button("导入 SO 文件",this::pick);load.setTextColor(WHITE);load.setBackground(bg(SEA,14));
        demo=button("本机实测",()->read(null));
        stretch(buttons,load,50);gap(buttons,10);stretch(buttons,demo,50);root.addView(buttons);
        filter.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int n,int a){}
            public void onTextChanged(CharSequence s,int start,int n,int a){}
            public void afterTextChanged(Editable s){refresh();}
        });
        Object kept=getLastNonConfigurationInstance();
        if(kept instanceof Object[]){
            Object[] v=(Object[])kept;report=(NativeReport)v[0];source=(String)v[1];events=(boolean)v[2];
            filter.setText((String)v[3]);
        }
        refresh();
    }
    @Override public Object onRetainNonConfigurationInstance(){return new Object[]{report,source,events,filter.getText().toString()};}
    void controls(){
        save.setEnabled(report!=null&&!busy);save.setAlpha(save.isEnabled()?1:.4f);
        load.setEnabled(!busy);demo.setEnabled(!busy);
    }
    void refresh(){
        controls();boolean sampled=report!=null&&report.sampled;
        hot.setBackground(bg(!events?DEEP:SOFT,11));hot.setTextColor(!events?WHITE:SUB);
        time.setBackground(bg(events?DEEP:SOFT,11));time.setTextColor(events?WHITE:SUB);
        time.setText(sampled?"采样时间线":"调用时间线");
        if(report==null){
            headline.setText("需要原生数据");
            subtitle.setText("流量统计无法显示函数调用。请导入应用导出的 SO 记录或已转换的 CPU 样本。");
            empty.setText("点「本机实测」可运行流迹自带的原生库。\n它不会读取其他应用的进程。");
            return;
        }
        String q=filter.getText().toString().trim().toLowerCase(Locale.ROOT);
        Set<String> libs=new HashSet<>();Set<Long> tids=new HashSet<>();
        visible=new ArrayList<>();int errors=0;
        for(Event e:report.entries)if(e.match(q)){
            visible.add(e);tids.add(e.tid);libs.add(e.lib);if(e.status.equals("error"))errors++;
        }
        stats=report.groups(visible);
        headline.setText(source+"  ·  "+visible.size()+(sampled?" 个样本":" 次调用"));
        subtitle.setText(libs.size()+" 个库    "+stats.size()+" 个函数    "+tids.size()+" 个线程"+
                (sampled?"\n命中数不代表调用次数，无法推算每次耗时。":
                "    "+errors+" 次错误\n"+(source.equals("本机实测")?"内置库包含一次主动输入校验失败。":"耗时包含子调用，不可相加作为总时长。")));
        empty.setText("没有匹配项");adapter.notifyDataSetChanged();list.setSelection(0);
    }
    void inspect(int i){
        String title,detail;
        if(events){
            Event e=visible.get(i);title=e.symbol;
            detail=e.lib+"\n线程 "+e.tid+"\n相对起点 "+e.start+" µs\n"+
                (e.sampled?"CPU 采样命中":"耗时 "+e.duration+" µs\n线程 CPU "+e.cpu+" µs\n状态 "+e.status);
        }else{
            Group g=stats.get(i);title=g.symbol;
            detail=g.lib+"\n"+(report.sampled?"采样命中 "+g.count:"调用 "+g.count+" 次 · 失败 "+g.errors+
                "\n累计耗时 "+g.duration+" µs\n累计 CPU "+g.cpu+" µs\nP95 "+g.p95+" µs\n最大 "+g.max+" µs");
        }
        new AlertDialog.Builder(this).setTitle(title).setMessage(detail).setPositiveButton("关闭",null)
            .setNeutralButton("筛选此函数",(d,w)->{events=true;filter.setText(title);}).show();
    }
    void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(i,OPEN);}catch(RuntimeException e){notice("没有可用的文件选择器");}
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
                    events=false;busy=false;filter.setText("");refresh();
                });
            }catch(IOException|LinkageError|RuntimeException e){
                runOnUiThread(()->{busy=false;controls();notice(uri==null?"原生库自测不可用":"导入失败，请检查 SO CSV 格式与文件大小");});
            }
        },"so-load").start();
    }
    static String us(long v){
        return v<1000?v+" µs":String.format(Locale.ROOT,"%.2f ms",v/1000.0);
    }
    final class Rows extends BaseAdapter {
        public int getCount(){return events?visible.size():stats.size();}
        public Object getItem(int i){return events?visible.get(i):stats.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View old,ViewGroup parent){
            LinearLayout row=(LinearLayout)old;
            if(row==null){
                row=box(true);row.setPadding(0,d(12),0,d(12));
                for(int j=0;j<3;j++){
                    TextView v=label("",j==0?15:12,j==0?INK:SUB,j==0);
                    v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);if(j>0)v.setPadding(0,d(4),0,0);row.addView(v);
                }
            }
            TextView title=(TextView)row.getChildAt(0),meta=(TextView)row.getChildAt(1),sub=(TextView)row.getChildAt(2);
            if(events){
                Event e=visible.get(i);title.setText(e.symbol);
                meta.setText(e.lib+"  ·  TID "+e.tid+"  ·  +"+us(e.start));
                sub.setText(e.sampled?"CPU 样本":"耗时 "+us(e.duration)+"   CPU "+us(e.cpu)+"   "+e.status);
                sub.setTextColor(e.status.equals("error")?RED:SEA);
            }else{
                Group g=stats.get(i);title.setText(g.symbol+"  × "+g.count);meta.setText(g.lib);
                sub.setText(report.sampled?"样本命中 "+g.count+" 次":"累计 "+us(g.duration)+"   P95 "+us(g.p95)+"   错误 "+g.errors);
                sub.setTextColor(g.errors>0?RED:SEA);
            }
            return row;
        }
    }
}
