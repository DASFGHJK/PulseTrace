package cn.pulsetrace.mobile;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import static cn.pulsetrace.mobile.Visuals.*;

final class TargetPicker extends BaseAdapter {
    private final MainActivity a;
    private final List<Trace.Target> entries=new ArrayList<>(), filtered=new ArrayList<>();
    private final Map<String,android.graphics.drawable.Drawable> icons=new HashMap<>();
    private EditText search;
    private TextView status;
    private AlertDialog dialog;
    TargetPicker(MainActivity a){this.a=a;}
    private int d(int n){return dp(a,n);}
    private void filter() {
        String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
        filtered.clear();
        for(Trace.Target t:entries) {
            if(q.isEmpty()||t.name.toLowerCase(Locale.ROOT).contains(q)||
                    t.pkg.toLowerCase(Locale.ROOT).contains(q)) filtered.add(t);
        }
        notifyDataSetChanged();
        status.setText(filtered.isEmpty()?"没有匹配的可启动应用":"仅列出当前用户可启动的应用");
    }
    void open() {
        LinearLayout panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(d(20),d(10),d(20),0);
        search=new EditText(a);search.setHint("搜索应用名称或包名");search.setSingleLine();
        search.setTextSize(15);search.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        panel.addView(search);
        status=new TextView(a);status.setTextColor(SUB);status.setTextSize(12);
        status.setPadding(0,d(6),0,d(6));status.setText("读取可见应用…");panel.addView(status);
        ListView list=new ListView(a);list.setAdapter(this);list.setDividerHeight(0);
        panel.addView(list,-1,Math.min(d(404),(int)(a.getResources().getDisplayMetrics().heightPixels*.48f)));
        search.addTextChangedListener(new TextWatcher(){
            public void afterTextChanged(Editable t){filter();}
            public void beforeTextChanged(CharSequence t,int s,int b,int c){}
            public void onTextChanged(CharSequence t,int s,int b,int c){}
        });
        list.setOnItemClickListener((parent,view,pos,id)->{
            Trace.Target target=filtered.get(pos);
            dialog.dismiss();a.picked(target);
        });
        dialog=new AlertDialog.Builder(a).setTitle("筛选应用").setView(panel)
                .setNeutralButton("整机流量",(d,w)->a.picked(Trace.DEVICE))
                .setNegativeButton("取消",null).create();
        if(a.masked)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        new Thread(()->{
            try {
                List<Trace.Target> found=Sources.targets(a);
                a.runOnUiThread(()->{
                    if(!dialog.isShowing() || a.isDestroyed())return;
                    entries.addAll(found);filter();
                });
            }catch(RuntimeException e){a.runOnUiThread(()->status.setText("读取失败，请重新打开筛选"));}
        },"pulse-apps").start();
    }
    public int getCount(){return filtered.size();}
    public Trace.Target getItem(int p){return filtered.get(p);}
    public long getItemId(int p){return p;}
    @Override public View getView(int pos,View old,ViewGroup parent) {
        LinearLayout row=(LinearLayout)old;
        if(row==null) {
            row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0,d(10),0,d(10));row.addView(new ImageView(a),d(34),d(34));
            LinearLayout col=new LinearLayout(a);col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(d(12),0,0,0);row.addView(col,new LinearLayout.LayoutParams(0,-2,1));
            for(int j=0;j<2;j++) {
                TextView t=new TextView(a);t.setTextSize(j==0?15:12);
                if(j==0)t.setTypeface(Typeface.DEFAULT_BOLD);
                t.setTextColor(j==0?INK:SUB);t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(t);
            }
        }
        Trace.Target target=getItem(pos);
        LinearLayout col=(LinearLayout)row.getChildAt(1);
        ((TextView)col.getChildAt(0)).setText(target.name+(target.shared?" · 仅事件":""));
        ((TextView)col.getChildAt(1)).setText(target.pkg);
        ImageView thumb=(ImageView)row.getChildAt(0);
        try {
            if(!icons.containsKey(target.pkg))icons.put(target.pkg,a.getPackageManager().getApplicationIcon(target.pkg));
            thumb.setImageDrawable(icons.get(target.pkg));
        } catch(android.content.pm.PackageManager.NameNotFoundException e){thumb.setImageDrawable(null);}
        return row;
    }
}
