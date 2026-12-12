package cn.pulsetrace.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Same seven fields as the SDK; CPU samples are never treated as timed calls. */
final class NativeReport {
    static final String HEADER="start_us,duration_us,cpu_us,tid,library,symbol,status";
    static final Pattern LABEL=Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.:+$~-]{0,119}");
    static final Pattern INTEGER=Pattern.compile("0|[1-9][0-9]{0,15}");
    static long number(String s) throws IOException {
        if(!INTEGER.matcher(s).matches())throw new IOException("数字格式不正确");
        long n=Long.parseLong(s);if(n>9007199254740991L)throw new IOException("数值溢出");
        return n;
    }
    static final class Event {
        final long start,duration,cpu,tid;
        final String lib,symbol,status;
        final boolean sampled;
        Event(String line)throws IOException{
            String[] v=line.split(",",-1);
            if(v.length!=7)throw new IOException("SO CSV 应为 7 列");
            start=number(v[0]);tid=number(v[3]);lib=v[4];symbol=v[5];status=v[6];
            sampled="sample".equals(status);
            if(!LABEL.matcher(lib).matches()||!lib.endsWith(".so")||!LABEL.matcher(symbol).matches()||tid<1)
                throw new IOException("SO 名称、函数标识或线程号不正确");
            if(sampled && (!v[1].isEmpty()||!v[2].isEmpty()))throw new IOException("采样点不能声明耗时");
            if(!sampled && !status.equals("ok")&&!status.equals("error"))throw new IOException("未知状态");
            duration=sampled?-1:number(v[1]);cpu=sampled?-1:number(v[2]);
        }
        String csv(){
            return start+","+(sampled?"":duration)+","+(sampled?"":cpu)+","+tid+","+lib+","+symbol+","+status;
        }
        boolean match(String q){
            return q.isEmpty()||lib.toLowerCase(Locale.ROOT).contains(q)||
                symbol.toLowerCase(Locale.ROOT).contains(q)||Long.toString(tid).equals(q);
        }
    }
    static final class Group {
        final String lib,symbol;
        final List<Long> times=new ArrayList<>();
        long duration,cpu,max,p95;
        int count,errors;
        Group(Event e){lib=e.lib;symbol=e.symbol;}
        void add(Event e) {
            count++;if(e.sampled)return;
            times.add(e.duration);duration=Math.addExact(duration,e.duration);
            cpu=Math.addExact(cpu,e.cpu);max=Math.max(max,e.duration);
            if(e.status.equals("error"))errors++;
        }
        void finish(){
            if(times.isEmpty())return;
            Collections.sort(times);p95=times.get((int)Math.ceil(.95*times.size())-1);
        }
    }
    final List<Event> entries=new ArrayList<>();
    boolean sampled;
    static NativeReport load(InputStream in)throws IOException {
        if(in==null)throw new IOException("无法打开文件");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        byte[] buf=new byte[8192];int n;
        while((n=in.read(buf))!=-1){
            if(bytes.size()+n>8388608)throw new IOException("文件不能超过 8 MiB");
            bytes.write(buf,0,n);
        }
        BufferedReader reader=new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes.toByteArray()),StandardCharsets.UTF_8));
        String h=reader.readLine();
        if(!HEADER.equals(h)&&!("\ufeff"+HEADER).equals(h))throw new IOException("请使用 SO 事件文件，流量 CSV 不含函数信息");
        NativeReport report=new NativeReport();
        long wall=0,cpu=0;
        for(String line;(line=reader.readLine())!=null;) {
            if(line.isEmpty())continue;
            if(line.length()>512||report.entries.size()>=20000)throw new IOException("最多 20,000 条，每行不超过 512 字符");
            Event e=new Event(line);
            if(!report.entries.isEmpty()&&report.sampled!=e.sampled)throw new IOException("不能混合采样与实测记录");
            if(!e.sampled){
                wall+=e.duration;cpu+=e.cpu;
                if(wall>9007199254740991L||cpu>9007199254740991L)throw new IOException("总时间超出范围");
            }
            report.entries.add(e);report.sampled=e.sampled;
        }
        if(report.entries.isEmpty())throw new IOException("文件不含事件");
        report.entries.sort(Comparator.comparingLong(e->e.start));
        return report;
    }
    List<Group> groups(List<Event> entries){
        Map<String,Group> map=new LinkedHashMap<>();
        for(Event e:entries)map.computeIfAbsent(e.lib+"/"+e.symbol,k->new Group(e)).add(e);
        List<Group> result=new ArrayList<>(map.values());
        for(Group g:result)g.finish();
        result.sort((a,b)->sampled?Integer.compare(b.count,a.count):Long.compare(b.duration,a.duration));
        return result;
    }
    void write(Writer out)throws IOException{
        out.write(HEADER+"\n");
        for(Event e:entries)out.write(e.csv()+"\n");
    }
}
