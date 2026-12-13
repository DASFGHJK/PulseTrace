package cn.pulsetrace.mobile;

import android.content.Context;
import android.graphics.*;
import android.view.View;

import java.util.*;
import static cn.pulsetrace.mobile.Trace.*;

final class Visuals {
    static final int WHITE=0xffffffff, MINT=0xff72f0c8, BLUE=0xffa0c4ff,
            DEEP=0xff102e3b, DIM=0xffbbd0da;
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
            rows=lines;empty=status;
            if(lines.isEmpty())setContentDescription(status);
            else {
                Line end=lines.get(lines.size()-1);
                setContentDescription("最近下载 "+bytes(end.rate(RX))+"/s，上传 "+bytes(end.rate(TX))+"/s");
            }
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight()-21*unit,top=9*unit;
            if(w<=0 || h<=top)return;
            p.setTextSize(unit*10.5f);p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(unit*.7f);p.setColor(0x28b9e0e5);
            p.setPathEffect(new DashPathEffect(new float[]{3*unit,4*unit},0));
            for(int n=0;n<=3;n++){
                float y=top+(h-top)*n/3;
                c.drawLine(0,y,w,y,p);
            }
            for(int n=1;n<6;n++)c.drawLine(w*n/6,top,w*n/6,h,p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);
            if(rows.isEmpty()){
                float x=w/2,y=(h+top)/2-4*unit;
                p.setColor(0xff1c484f);c.drawCircle(x,y,17*unit,p);
                p.setColor(0x885cbaa6);p.setStrokeWidth(.75f*unit);
                p.setStyle(Paint.Style.STROKE);c.drawCircle(x,y,17*unit,p);
                p.setColor(MINT);p.setStrokeWidth(1.8f*unit);p.setStrokeJoin(Paint.Join.ROUND);
                Path glyph=new Path();
                glyph.moveTo(x-10*unit,y);glyph.rLineTo(5*unit,0);glyph.rLineTo(3*unit,-7*unit);
                glyph.rLineTo(4*unit,14*unit);glyph.rLineTo(3*unit,-7*unit);glyph.rLineTo(5*unit,0);
                c.drawPath(glyph,p);p.setStyle(Paint.Style.FILL);p.setColor(DIM);p.setTextSize(12*unit);
                c.drawText(empty,x,y+35*unit,p);return;
            }
            long peak=0;
            for(Line l:rows) peak=Math.max(peak,Math.max(l.rate(RX),l.rate(TX)));
            Line last=rows.get(rows.size()-1),first=rows.get(0);
            long range=Math.max(1,last.at-first.at+first.span);
            for(int k:new int[]{TX,RX}) {
                Path line=new Path();
                float x=0,y=h;
                int color=k==RX?MINT:BLUE;
                for(int i=0;i<rows.size();i++) {
                    Line l=rows.get(i);
                    y=h-(h-top)*.93f*l.rate(k)/Math.max(1,peak);
                    if(i==0)line.moveTo(0,y);
                    x=(w-3*unit)*(1-(last.at-l.at)/(float)range);
                    line.lineTo(x,y);
                }
                Path fill=new Path(line);fill.lineTo(x,h);fill.lineTo(0,h);fill.close();
                p.setStyle(Paint.Style.FILL);
                p.setShader(new LinearGradient(0,top,0,h,(color & 0xffffff)|0x44000000,
                        color & 0xffffff,Shader.TileMode.CLAMP));
                c.drawPath(fill,p);p.setShader(null);
                p.setColor(color);p.setStrokeWidth(2*unit);
                p.setStrokeJoin(Paint.Join.ROUND); p.setStyle(Paint.Style.STROKE);c.drawPath(line,p);
                p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,2.8f*unit,p);
            }
            p.setColor(DIM);p.setTextAlign(Paint.Align.LEFT);
            c.drawText("−"+Math.max(1,Math.round(range/1000f))+" s",0,h+17*unit,p);
            p.setTextAlign(Paint.Align.CENTER);
            c.drawText("峰值 "+bytes(peak)+"/s",w/2,h+17*unit,p);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("最近",w,h+17*unit,p);
        }
    }
    static class Split extends View {
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        long rx,tx;
        final Skin skin;
        Split(Skin s){super(s.host);skin=s;}
        void show(long r,long t) {rx=r;tx=t;invalidate();}
        @Override protected void onDraw(Canvas c) {
            float w=getWidth(),h=getHeight();
            p.setColor(rx+tx==0?skin.SOFT:skin.AZURE);
            c.drawRoundRect(0,0,w,h,h/2,h/2,p);
            if(rx>0) {
                c.save();c.clipRect(0,0,w * (rx / (float)(rx + tx)),h);
                p.setColor(skin.SEA); c.drawRoundRect(0,0,w,h,h/2,h/2,p);
                c.restore();
            }
        }
    }
}
