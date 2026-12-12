package cn.pulsetrace.mobile;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** First-party debug builds only. No request objects, headers, URLs, bodies or arbitrary values. */
public final class PulseDebug {
    public enum Action { CHECK, LIST, DETAIL, UPLOAD, DOWNLOAD, SYNC, COMPUTE, OTHER }
    public enum Method { GET, POST, PUT, PATCH, DELETE, HEAD }
    public enum Scheme { HTTP, HTTPS }
    private static final String BASE="kind,id,parent_id,start_us,duration_us,cpu_us,tid,library,symbol,status,items,input_bytes,code,result_count,output_bytes,scheme,method,action,api,abi,version";
    public static final String HEADER=BASE+",user_us,kernel_us,voluntary_switches,involuntary_switches,minor_faults,major_faults";
    static final int MAX=10000;
    static final Pattern LABEL=Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.:+$~-]{0,119}");
    private final String environment;
    private final long origin=System.nanoTime();
    private final ArrayList<Row> rows=new ArrayList<>();
    private int serial=0;
    private boolean sealed;
    private static void check(boolean ok){if(!ok)throw new IllegalArgumentException("无效的调试记录");}
    private static long num(String v){
        check(!v.isEmpty()&&v.length()<=16);
        long n=Long.parseLong(v);
        check(n>=0 && n<=9007199254740991L && Long.toString(n).equals(v));return n;
    }
    private static String env(int api,String abi,String version){
        check((api==0||api>=21)&&api<=999);
        check(Arrays.asList("host","armeabi-v7a","arm64-v8a","x86","x86_64","riscv64","other").contains(abi));
        check((api==0)==abi.equals("host"));
        check(version.matches("[0-9]{1,5}(\\.[0-9]{1,5}){0,3}"));
        return api+","+abi+","+version;
    }
    public PulseDebug(int api,String abi,String version){environment=env(api,abi,version);}
    private long now(){return (System.nanoTime()-origin)/1000;}
    private synchronized int reserve(int n){
        if(sealed||serial+n>MAX)throw new IllegalStateException("记录已结束或超出上限");
        int base=serial;serial+=n;return base;
    }
    private static String opt(int n){check(n>=-1);return n<0?"":Integer.toString(n);}
    private synchronized void add(String[] v){
        rows.add(new Row(String.join(",",v)+","+environment));
    }
    public final class Span implements AutoCloseable {
        final int id;
        final long start;
        private final String[] fields=new String[18];
        private boolean closed,failed;
        private final boolean request;
        private int statusCode=0,input=-1,output=-1;
        private Span(Span parent,Action action,Scheme scheme,Method method){
            check(action!=null);
            request=scheme!=null;
            if(request)check(method!=null);
            Arrays.fill(fields,"");
            synchronized(PulseDebug.this){
                if(parent!=null)check(parent.owner()==PulseDebug.this&&!parent.closed&&!parent.request);
                id=reserve(1)+1;start=now();
            }
            fields[0]=request?"http":"task";fields[1]=""+id;fields[2]=parent==null?"0":""+parent.id;
            fields[3]=""+start;fields[6]=""+Thread.currentThread().getId();
            fields[17]=action.name();
            if(request){fields[15]=scheme.name();fields[16]=method.name();}
        }
        private PulseDebug owner(){return PulseDebug.this;}
        public void response(int status,int sentBytes,int receivedBytes){
            check(request&&!closed&&status>=100&&status<=599&&sentBytes>=-1&&receivedBytes>=-1);
            statusCode=status;input=sentBytes;output=receivedBytes;
        }
        public void fail(){check(!closed);failed=true;}
        public void close(){
            synchronized(PulseDebug.this){
                if(closed)return;
                closed=true;
                fields[4]=""+(now()-start);
                fields[9]=(failed||(request&&(statusCode<200||statusCode>=400)))?"error":"ok";
                if(request){
                    fields[12]=""+statusCode;fields[11]=opt(input);fields[14]=opt(output);
                }
                add(fields);
            }
        }
    }
    public Span task(Span parent,Action action){return new Span(parent,action,null,null);}
    public Span request(Span parent,Scheme scheme,Method method,Action action){
        check(scheme!=null);return new Span(parent,action,scheme,method);
    }
    /** JNI callback must run synchronously and return a completed PulseSpans Book. */
    public void nativeBlock(Span parent,Supplier<String> invoke) {
        check(parent!=null&&parent.owner()==this&&!parent.closed&&!parent.request);
        long anchor=now();String block=invoke.get();
        check(block!=null&&block.length()<=4*1024*1024);
        if(block.endsWith("\n"))block=block.substring(0,block.length()-1);
        String[] lines=block.split("\n",MAX+1);check(lines.length>0&&lines.length<=MAX);
        ArrayList<String[]> parsed=new ArrayList<>();
        for(String l:lines){
            check(l.length()<=640);String[] c=l.split(",",-1);check(c.length==13||c.length==19);parsed.add(c);
        }
        parsed.sort(Comparator.comparingLong(c->num(c[0])));
        synchronized(this){
            check(!parent.closed&&!sealed&&serial+parsed.size()<=MAX);
            ArrayList<Row> pending=new ArrayList<>();
            for(String[] c:parsed){
                int local=pending.size()+1;
                check(num(c[0])==local && num(c[1])<local);
                String[] f=new String[18];Arrays.fill(f,"");
                f[0]="native";f[1]=""+(serial+local);
                f[2]=""+(c[1].equals("0")?parent.id:serial+num(c[1]));
                f[3]=""+(anchor+num(c[2]));f[4]=c[3];f[5]=c[4];f[6]=c[5];f[7]=c[6];f[8]=c[7];
                f[9]=c[10].equals("0")?"ok":"error";f[10]=opt(Integer.parseInt(c[8]));f[11]=opt(Integer.parseInt(c[9]));
                f[12]=c[10];f[13]=opt(Integer.parseInt(c[11]));f[14]=opt(Integer.parseInt(c[12]));
                String counters=c.length==19?","+String.join(",",Arrays.copyOfRange(c,13,19)):"";
                pending.add(new Row(String.join(",",f)+","+environment+counters));
            }
            reserve(pending.size());rows.addAll(pending);
        }
    }
    public synchronized Report finish(){
        if(serial!=rows.size()||serial==0)throw new IllegalStateException("没有已完成的事件或仍有开放的作用域");
        Report out=new Report(rows);sealed=true;return out;
    }

    public static final class Row {
        final String[] v;
        public final int id,parent;
        public final long start,duration;
        public final String kind,status,label;
        public final boolean error,hasKernel;
        private Row(String line){
            check(line.length()<=640);
            String[] parts=line.split(",",-1);check(parts.length==21||parts.length==27);
            v=Arrays.copyOf(parts,27);
            if(parts.length==21)Arrays.fill(v,21,27,"");
            hasKernel=!v[21].isEmpty();
            if(hasKernel){
                check(v[0].equals("native"));
                for(int c=21;c<=26;c++)num(v[c]);
            }else blank(22,23,24,25,26);
            kind=v[0];status=v[9];error=status.equals("error");
            check(error||status.equals("ok"));
            check(num(v[1])<=MAX&&num(v[2])<=MAX);
            id=Integer.parseInt(v[1]);parent=Integer.parseInt(v[2]);
            check(id>0&&parent<id);
            start=num(v[3]);duration=num(v[4]);check(start+duration<=9007199254740991L&&num(v[6])>0);
            for(int i:new int[]{10,11,13,14})if(!v[i].isEmpty())check(num(v[i])<=Integer.MAX_VALUE);
            check(env(Integer.parseInt(v[18]),v[19],v[20]).equals(v[18]+","+v[19]+","+v[20]));
            if(kind.equals("native")){
                check(num(v[5])>=0&&v[7].endsWith(".so")&&LABEL.matcher(v[7]).matches()&&LABEL.matcher(v[8]).matches());
                check(v[12].matches("0|-?[1-9][0-9]{0,3}") && error!=v[12].equals("0"));
                blank(15,16,17);label=v[8];
            }else{
                blank(5,7,8,10,13);Action.valueOf(v[17]);
                if(kind.equals("http")){
                    Scheme.valueOf(v[15]);Method.valueOf(v[16]);long code=num(v[12]);
                    check(code==0||(code>=100&&code<=599));check(error||(code>=200&&code<400));
                    label=v[16]+" · "+v[17];
                }else{check(kind.equals("task"));blank(11,12,14,15,16);label=v[17];}
            }
        }
        private void blank(int... columns){for(int i:columns)check(v[i].isEmpty());}
        public String value(int column){return v[column].isEmpty()?"—":v[column];}
        public String csv(){return String.join(",",v);}
    }
    public static final class Report {
        public final List<Row> rows;
        public final String abi,version;
        public final int api;
        private final int[] roots,levels;
        private Report(List<Row> all){
            check(!all.isEmpty()&&all.size()<=MAX);
            List<Row> sorted=new ArrayList<>(all);
            sorted.sort(Comparator.comparingInt(r->r.id));Row head=sorted.get(0);
            api=Integer.parseInt(head.v[18]);abi=head.v[19];version=head.v[20];
            roots=new int[all.size()+1];levels=new int[roots.length];
            int expected=1;
            for(Row r:sorted){
                check(r.id==expected++&&r.v[18].equals(head.v[18])&&r.v[19].equals(abi)&&r.v[20].equals(version));
                if(r.parent!=0){
                    Row p=sorted.get(r.parent-1);
                    check(!p.kind.equals("http") && p.start<=r.start && r.start+r.duration<=p.start+p.duration);
                    levels[r.id]=levels[p.id]+1;check(levels[r.id]<=128);
                }
                roots[r.id]=r.parent==0?r.id:roots[r.parent];
            }
            sorted.sort(Comparator.comparingLong(r->r.start));
            rows=Collections.unmodifiableList(sorted);
        }
        public int root(Row r){return roots[r.id];}
        public int depth(Row r){return levels[r.id];}
        public void write(Writer out)throws IOException{
            out.write(HEADER+"\n");for(Row row:rows)out.write(row.csv()+"\n");
        }
    }
    public static Report read(InputStream source)throws IOException{
        if(source==null)throw new IOException("找不到文件");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[8192];int n;
        while((n=source.read(buf))!=-1){
            if(out.size()+n>6*1024*1024)throw new IOException("报告过大");out.write(buf,0,n);
        }
        BufferedReader in=new BufferedReader(new StringReader(new String(out.toByteArray(),StandardCharsets.UTF_8)));
        String h=in.readLine();
        if(h!=null&&h.startsWith("\ufeff"))h=h.substring(1);
        boolean legacy=BASE.equals(h);
        if(!legacy&&!HEADER.equals(h))throw new IOException("需要联调文件");
        ArrayList<Row> data=new ArrayList<>();
        try{
            for(String line;(line=in.readLine())!=null;){
                if(line.isEmpty())continue;
                check(data.size()<MAX && line.length()<=640 && line.chars().filter(c->c==44).count()==(legacy?20:26));data.add(new Row(line));
            }
            return new Report(data);
        }catch(IllegalArgumentException e){throw new IOException("联调文件的字段或调用关系无效",e);}
    }
}
