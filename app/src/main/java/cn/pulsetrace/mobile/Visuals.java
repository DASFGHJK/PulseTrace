package cn.pulsetrace.mobile;

import android.content.Context;
import android.graphics.*;
import android.view.View;

import java.util.*;
import static cn.pulsetrace.mobile.Trace.*;

final class Visuals {
    static final int PAPER=0xfff4f6f8, INK=0xff152e37, SUB=0xff5c7079,
        SOFT=0xffe6ecef, WHITE=0xffffffff, SEA=0xff007664, PALE=0xffddf4ec,
        MINT=0xff6cf1c5, BLUE=0xff9cbfff, DEEP=0xff102e38, DIM=0xffaec5ca,
        AZURE=0xff4269c8, RED=0xffb63939;
    static int dp(Context c,int px){return Math.round(px*c.getResources().getDisplayMetrics().density);}
    static String clock(long ms) {
        long t=Math.max(0,ms/1000);
        return String.format(Locale.ROOT,"%02d:%02d:%02d",t/3600,t/60%60,t%60);
    }
    static String bytes(long n) {
        if(n<0) return "—";
        if(n<1024)return n+" B";
        String[] u={"B","KiB","MiB","GiB","TiB","PiB","EiB"};
        int i=0; double d=n;
        while(d>=1024 && i<u.length-1){i++;d/=1024;}
        return String.format(Locale.ROOT,d>=100?"%.0f %s":d>=10?"%.1f %s":"%.2f %s",d,u[i]);
    }
    static class Chart extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        final float unit;
        List<Line> rows=Collections.emptyList();
        String empty="";
        Chart(Context c) {super(c); unit=getResources().getDisplayMetrics().density;}
        void show(List<Line> lines,String status) {
            rows=lines;empty=status;invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight()-21*unit,top=9*unit;
            if(w<=0 || h<=top)return;
            p.setTextSize(unit*10.5f);p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(unit*.7f);p.setColor(0xff34505a);
            for(int n=0;n<=3;n++) {
                float y=top+(h-top)*n/3;
                c.drawLine(0,y,w,y,p);
            }
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
            if(rows.isEmpty()) {
                p.setColor(DIM);p.setTextSize(unit*12);
                c.drawText(empty,w/2,(h+top)/2+unit*4,p);
                return;
            }
            long peak=1;
            for(Line l:rows) peak=Math.max(peak,Math.max(l.rate(RX),l.rate(TX)));
            Line last=rows.get(rows.size()-1),first=rows.get(0);
            long range=Math.max(1,last.at-first.at+first.span);
            for(int k:new int[]{TX,RX}) {
                Path line=new Path();
                float x=0,y=h;
                int color=k==RX?MINT:BLUE;
                for(int i=0;i<rows.size();i++) {
                    Line l=rows.get(i);
                    y=h-(h-top)*.93f*l.rate(k)/peak;
                    if(i==0)line.moveTo(0,y);
                    x=(w-3*unit)*(1-(last.at-l.at)/(float)range);
                    line.lineTo(x,y);
                }
                Path fill=new Path(line);fill.lineTo(x,h);fill.lineTo(0,h);fill.close();
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0,top,0,h,(color & 0xffffff)|0x44000000,
                        color & 0xffffff,Shader.TileMode.CLAMP));
                c.drawPath(fill,p);p.setShader(null);
                p.setColor(color);p.setStrokeWidth(1.75f*unit);
                p.setStrokeJoin(Paint.Join.ROUND); p.setStyle(Paint.Style.STROKE);c.drawPath(line,p);
                p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,2.8f*unit,p);
            }
            p.setColor(DIM);p.setTextAlign(Paint.Align.LEFT);
            c.drawText("−"+Math.max(1,Math.round(range/1000f))+" s",0,h+17*unit,p);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText("峰值 "+bytes(peak==1 && rows.stream().allMatch(Line::quiet)?0:peak)+"/s",w/2,h+17*unit,p);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("最近",w,h+17*unit,p);
        }
    }
    static class Split extends View {
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        long rx,tx;
        Split(Context c){super(c);}
        void show(long r,long t) {rx=r;tx=t;invalidate();}
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            p.setColor(rx+tx==0?SOFT:AZURE);
            c.drawRoundRect(0,0,w,h,h/2,h/2,p);
            if(rx>0) {
                c.save();c.clipRect(0,0,w * (rx / (float)(rx + tx)),h);
                p.setColor(SEA); c.drawRoundRect(0,0,w,h,h/2,h/2,p);
                c.restore();
            }
        }
    }
}
