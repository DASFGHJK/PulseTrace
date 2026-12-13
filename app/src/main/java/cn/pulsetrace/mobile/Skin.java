package cn.pulsetrace.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.Canvas;
import android.graphics.drawable.*;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import static cn.pulsetrace.mobile.Visuals.*;

/** Per-activity palette: a configuration change recreates the palette and its views. */
class Skin {
    final Activity host;
    final boolean night,shortScreen,narrow;
    final int PAPER,INK,SUB,SOFT,LINE,CARD,SEA,PALE,AZURE,SKY,RED,PINK,PRIMARY;
    Skin(Activity context){
        host=context;
        Configuration cfg=context.getResources().getConfiguration();
        night=(cfg.uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES;
        shortScreen=cfg.screenHeightDp<530;
        narrow=cfg.screenWidthDp<360||cfg.fontScale>1.17f;
        PAPER=night?0xff0b141c:0xfff3f6f8;
        CARD=night?0xff15232e:WHITE;
        INK=night?0xffe8f1f5:0xff132e39;
        SUB=night?0xffa0b5c2:0xff586e7b;
        SOFT=night?0xff203440:0xffe6edf0;
        LINE=night?0xff263946:0xffdfe7eb;
        SEA=night?0xff62e3c2:0xff007369;
        PALE=night?0xff163e3c:0xffdcf5ee;
        AZURE=night?0xffa0baff:0xff3f5fbc;
        SKY=night?0xff213858:0xffe9eeff;
        RED=night?0xffff9993:0xffb93639;
        PINK=night?0xff472c33:0xffffe9e6;
        PRIMARY=night?0xff007e71:0xff00786b;
    }
    int d(int n){return dp(host,n);}
    int side(){return d(narrow?12:16);}
    LinearLayout box(boolean vertical){
        LinearLayout v=new LinearLayout(host);
        v.setOrientation(vertical?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        if(!vertical)v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    LinearLayout row(){return box(false);}
    void gap(LinearLayout l,int n){l.addView(new Space(host),d(n),d(n));}
    void grow(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    void stretch(LinearLayout l,View v,int h){l.addView(v,new LinearLayout.LayoutParams(0,d(h),1));}
    void fill(LinearLayout l,View v){l.addView(v,new LinearLayout.LayoutParams(-1,0,1));}
    GradientDrawable bg(int color,int r){
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(d(r));return b;
    }
    GradientDrawable surface(int radius){
        GradientDrawable b=bg(CARD,radius);b.setStroke(Math.max(1,d(1)/2),LINE);return b;
    }
    GradientDrawable hero(){
        GradientDrawable b=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff103e41,0xff102e3b,0xff172c43});
        b.setCornerRadius(d(21));
        if(night)b.setStroke(1,0xff32505a);
        return b;
    }
    TextView txt(String s,int size,int color,boolean bold){
        TextView t=new TextView(host);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setFontFeatureSettings("tnum");
        return t;
    }
    void one(TextView t){t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);}
    void fit(TextView t,int min,int max){
        t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);
        t.setAutoSizeTextTypeUniformWithConfiguration(min,max,1,TypedValue.COMPLEX_UNIT_SP);
    }
    void press(View v,Runnable fn){
        v.setFocusable(true);v.setOnClickListener(z->fn.run());
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(0x3053cdb3),null,bg(WHITE,13)));
    }
    // Center a left icon and its label as one unit, even in a full-width action.
    private final class ButtonLabel extends TextView {
        ButtonLabel(){super(host);}
        @Override protected void onDraw(Canvas canvas){
            Drawable icon=getCompoundDrawables()[0];
            if(icon!=null&&getLayout()!=null){
                int free=getWidth()-getCompoundPaddingLeft()-getCompoundPaddingRight();
                int offset=Math.max(0,Math.round((free-getLayout().getLineWidth(0))/2f));
                icon.getBounds().offsetTo(offset,0);
            }
            super.onDraw(canvas);
        }
    }
    TextView button(String s,int fg,int color,Runnable fn){
        TextView t=new ButtonLabel();t.setText(s);t.setTextSize(14);t.setIncludeFontPadding(false);
        t.setTextColor(fg);t.setTypeface(Typeface.DEFAULT_BOLD);t.setGravity(Gravity.CENTER);
        t.setBackground(color==CARD?surface(14):bg(color,14));
        t.setPadding(d(narrow?7:11),0,d(narrow?7:11),0);fit(t,11,14);press(t,fn);return t;
    }
    Drawable image(int resource,int tint,int size){
        Drawable icon=host.getDrawable(resource).mutate();icon.setTint(tint);
        icon.setBounds(0,0,d(size),d(size));return icon;
    }
    void leading(TextView v,int resource,int tint,int size){
        v.setCompoundDrawablePadding(d(6));
        v.setCompoundDrawables(resource==0?null:image(resource,tint,size),null,null,null);
    }
    ImageView icon(int resource,int tint,int padding){
        ImageView iv=new ImageView(host);iv.setImageResource(resource);iv.setColorFilter(tint);
        iv.setPadding(d(padding),d(padding),d(padding),d(padding));return iv;
    }
    ImageView iconButton(String description,int id,Runnable fn){
        ImageView v=icon(id,INK,11);v.setContentDescription(description);
        v.setBackground(surface(15));press(v,fn);return v;
    }
    void selected(TextView t,boolean on){
        t.setSelected(on);
        t.setTextColor(on?SEA:SUB);
        t.setBackground(on?bg(CARD,11):null);t.setElevation(on?d(1):0);
    }
    LinearLayout segmented(){
        LinearLayout l=row();l.setBackground(bg(SOFT,14));
        l.setPadding(d(4),d(4),d(4),d(4));return l;
    }
    void hideKeyboard(EditText input){
        input.clearFocus();
        host.getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(),0);
    }
    // Use a separate accessible button rather than intercepting touch coordinates in the field.
    LinearLayout search(EditText input,String hint,Runnable callback){
        LinearLayout bar=row();bar.setBackground(surface(14));bar.setPadding(d(12),0,d(3),0);
        bar.addView(icon(R.drawable.ui_find,SUB,0),d(18),d(18));
        input.setSingleLine();input.setHint(hint);input.setTextColor(INK);input.setHintTextColor(SUB);
        input.setBackground(null);input.setPadding(d(9),0,0,0);input.setTextSize(14);
        input.setSaveEnabled(false);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setOnEditorActionListener((v,id,key)->{hideKeyboard(input);return true;});
        stretch(bar,input,46);
        ImageView clear=icon(R.drawable.ui_clear,SUB,11);clear.setVisibility(View.GONE);
        clear.setContentDescription("清空搜索");press(clear,()->{input.setText("");hideKeyboard(input);});
        bar.addView(clear,d(42),d(42));
        input.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int n,int a){}
            public void onTextChanged(CharSequence s,int start,int n,int a){}
            public void afterTextChanged(Editable s){
                clear.setVisibility(s.length()==0?View.GONE:View.VISIBLE);callback.run();
            }
        });
        return bar;
    }
    void divider(LinearLayout parent){
        View v=new View(host);v.setBackgroundColor(LINE);parent.addView(v,-1,Math.max(1,d(1)/2));
    }
    /** Keep detail values aligned even when the event label is long. */
    final class Detail {
        private final LinearLayout body=box(true);
        private final AlertDialog.Builder builder=new AlertDialog.Builder(host);
        Detail(String title){
            ScrollView scroll=new ScrollView(host);scroll.addView(body);
            body.setPadding(d(22),d(8),d(22),d(6));
            builder.setTitle(title).setView(scroll).setPositiveButton("关闭",null);
        }
        Detail note(String text){
            TextView t=txt(text,13,SUB,false);t.setLineSpacing(d(3),1);
            t.setPadding(0,d(7),0,d(7));body.addView(t);return this;
        }
        Detail group(String name){
            TextView t=txt(name,13,SEA,true);t.setPadding(0,d(12),0,d(6));body.addView(t);divider(body);return this;
        }
        Detail item(String name,String text){
            LinearLayout l=row();l.setPadding(0,d(6),0,d(6));body.addView(l);
            l.addView(txt(name,13,SUB,false),d(94),-2);
            TextView value=txt(text,14,INK,true);value.setGravity(Gravity.END);grow(l,value);return this;
        }
        Detail action(String text,Runnable fn){builder.setNeutralButton(text,(z,w)->fn.run());return this;}
        void show(){
            AlertDialog dialog=builder.create();
            Window w=dialog.getWindow();
            if((host.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0)
                w.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            w.setBackgroundDrawable(new InsetDrawable(bg(CARD,22),d(14)));
            dialog.show();
        }
    }
}
