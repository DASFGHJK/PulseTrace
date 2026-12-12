package cn.pulsetrace.mobile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class NativeReportTest {
    static void check(boolean v){if(!v)throw new AssertionError();}
    static NativeReport parse(String s) throws IOException {
        return NativeReport.load(new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8)));
    }
    public static void main(String[] args)throws Exception{
        NativeReport r;
        try(FileInputStream in=new FileInputStream("tests/native-selftest.csv")){r=NativeReport.load(in);}
        check(!r.sampled && r.entries.size()==19);
        List<NativeReport.Group> groups=r.groups(r.entries);
        check(groups.size()==4);
        NativeReport.Group sum=groups.stream().filter(g->g.symbol.equals("checksum")).findFirst().orElseThrow();
        check(sum.count==13 && sum.errors==1 && sum.p95<=sum.max);
        StringWriter out=new StringWriter();r.write(out);
        check(parse(out.toString()).entries.size()==19);
        NativeReport sampled=parse(NativeReport.HEADER+"\n4,,,203,libimage.so,render,sample\n2,,,203,libimage.so,render,sample\n");
        check(sampled.sampled&&sampled.entries.get(0).start==2&&sampled.groups(sampled.entries).get(0).count==2);
        for(String bad:new String[]{"10,3,3,10,lib.so,foo,sample","1,2,3,1,lib.so,=x,ok","1,3,2,0,lib.so,f,ok"}){
            try{parse(NativeReport.HEADER+"\n"+bad);throw new AssertionError("invalid accepted");}
            catch(IOException expected){check(expected.getMessage()!=null);}
        }
        System.out.println("PASS SO: import, ordering, aggregation, round trip, samples, invalid input.");
    }
}
