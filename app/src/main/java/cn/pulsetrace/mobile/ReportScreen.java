package cn.pulsetrace.mobile;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import static cn.pulsetrace.mobile.Visuals.*;

abstract class ReportScreen extends Activity {
    static final int OPEN=71, SAVE=72;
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
    LinearLayout reportRoot(){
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
        return root;
    }
    void notice(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        try{startActivityForResult(i,OPEN);}catch(RuntimeException e){notice("没有可用的文件选择器");}
    }
    static String us(long v){
        return v<1000?v+" µs":String.format(Locale.ROOT,"%.2f ms",v/1000.0);
    }
}
