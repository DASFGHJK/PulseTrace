package cn.pulsetrace.mobile;

import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.KeyStore;
import javax.net.ssl.*;
import static cn.pulsetrace.mobile.PulseDebug.*;

public final class DebugTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    static SSLContext tls(Path path)throws Exception{
        char[] password="test-only".toCharArray();
        KeyStore keys=KeyStore.getInstance("PKCS12");
        try(InputStream input=Files.newInputStream(path)){keys.load(input,password);}
        KeyManagerFactory km=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());km.init(keys,password);
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(keys);
        SSLContext ctx=SSLContext.getInstance("TLS");
        ctx.init(km.getKeyManagers(),tm.getTrustManagers(),null);return ctx;
    }
    static void respond(HttpExchange e)throws IOException{
        try{
            int status=e.getRequestMethod().equals("POST")?201:503;
            e.getRequestBody().readAllBytes();
            byte[] body="private_body_marker".getBytes(StandardCharsets.UTF_8);
            e.sendResponseHeaders(status,body.length);
            e.getResponseBody().write(body);
        }finally{e.close();}
    }
    static void request(PulseDebug api,PulseDebug.Span root,HttpServer srv,SSLContext tls)throws Exception{
        boolean secure=srv instanceof HttpsServer;
        URL url=new URL(secure?"https":"http","127.0.0.1",srv.getAddress().getPort(),"/job?token=private_query_marker");
        HttpURLConnection c=(HttpURLConnection)url.openConnection(Proxy.NO_PROXY);
        if(secure)((HttpsURLConnection)c).setSSLSocketFactory(tls.getSocketFactory());
        c.setConnectTimeout(4000);c.setReadTimeout(4000);c.setRequestProperty("X-Private-Test","private_header_marker");
        Method method=secure?Method.POST:Method.GET;c.setRequestMethod(method.name());
        byte[] payload="private_send_marker".getBytes(StandardCharsets.UTF_8);
        try(PulseDebug.Span request=api.request(root,secure?Scheme.HTTPS:Scheme.HTTP,method,secure?Action.UPLOAD:Action.CHECK)){
            if(secure){
                c.setDoOutput(true);
                try(OutputStream o=c.getOutputStream()){o.write(payload);}
            }
            int status=c.getResponseCode();
            try(InputStream reply=status>=400?c.getErrorStream():c.getInputStream()){
                request.response(status,secure?payload.length:0,reply.readAllBytes().length);
            }
            check(secure?status==201:status==503);
        }finally{c.disconnect();}
    }
    static void reject(String csv)throws Exception{
        try{PulseDebug.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));throw new AssertionError("bad report accepted");}
        catch(IOException expected){check(expected.getMessage()!=null);}
    }
    static void checkLifecycle()throws Exception{
        PulseDebug sdk=new PulseDebug(35,"arm64-v8a","1.2.0");
        try(PulseDebug.Span root=sdk.task(null,Action.SYNC)){
            try{sdk.finish();throw new AssertionError("unfinished session");}
            catch(IllegalStateException expected){check(expected.getMessage()!=null);}
            try(PulseDebug.Span drop=sdk.request(root,Scheme.HTTPS,Method.GET,Action.LIST)){
                drop.fail();drop.close();
            }
            try{sdk.nativeBlock(root,()->"broken");throw new AssertionError("invalid block accepted");}
            catch(IllegalArgumentException expected){check(expected.getMessage()!=null);}
        }
        try(PulseDebug.Span task=sdk.task(null,Action.CHECK)){
            try(PulseDebug.Span request=sdk.request(task,Scheme.HTTP,Method.HEAD,Action.CHECK)){
                request.response(204,0,-1);
            }
        }
        Report report=sdk.finish();check(report.rows.size()==4);
        Row failed=report.rows.get(1),success=report.rows.get(3);
        check(failed.error&&failed.value(12).equals("0")&&report.root(failed)==1);
        check(!success.error&&success.value(14).equals("—")&&report.root(success)==3);
        try{sdk.task(null,Action.OTHER);throw new AssertionError("sealed session");}
        catch(IllegalStateException expected){check(expected.getMessage()!=null);}
    }
    public static void main(String[] args)throws Exception{
        checkLifecycle();
        try(InputStream in=Files.newInputStream(Path.of("tests/kernel-selftest.csv"))){
            Report android=PulseDebug.read(in);
            check(android.rows.stream().filter(row->row.hasKernel).count()==8);
            Row sample=android.rows.stream().filter(row->row.label.equals("pageAndWait")).findFirst().orElseThrow();
            check(sample.value(22).equals("89")&&sample.value(25).equals("65"));
            StringWriter copy=new StringWriter();android.write(copy);
            check(copy.toString().equals(Files.readString(Path.of("tests/kernel-selftest.csv"))));
            reject(copy.toString().replace(",65,0",",,0"));
            reject(copy.toString().replace(",65,0",",-1,0"));
        }
        Path folder=Path.of(args[0]);
        SSLContext tls=tls(folder.resolve("localhost.p12"));
        InetSocketAddress addr=new InetSocketAddress("127.0.0.1",0);
        HttpServer http=HttpServer.create(addr,0);
        HttpsServer https=HttpsServer.create(addr,0);https.setHttpsConfigurator(new HttpsConfigurator(tls));
        http.createContext("/job",DebugTest::respond);https.createContext("/job",DebugTest::respond);
        http.start();https.start();
        PulseDebug recorder=new PulseDebug(0,"host","1.2.0");
        try(PulseDebug.Span root=recorder.task(null,Action.SYNC)){
            request(recorder,root,http,tls);
            recorder.nativeBlock(root,()->{
                try{
                    Process task=new ProcessBuilder(folder.resolve("flow").toAbsolutePath().toString()).start();
                    String raw=new String(task.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
                    check(task.waitFor()==0);return raw;
                }catch(Exception e){throw new RuntimeException(e);}
            });
            request(recorder,root,https,tls);
        }finally{https.stop(0);http.stop(0);}
        Report r=recorder.finish();StringWriter w=new StringWriter();r.write(w);String csv=w.toString();
        check(!csv.contains("private_")&&!csv.contains("127.0.0.1")&&!csv.contains("token")&&!csv.contains("/job"));
        Report read=PulseDebug.read(new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
        check(read.rows.size()==10&&read.rows.stream().allMatch(row->read.root(row)==1));
        check(read.rows.stream().filter(row->row.error).count()==3);
        check(read.rows.stream().anyMatch(row->row.label.equals("positiveCount")&&row.value(10).equals("256")&&row.value(13).equals("85")&&read.depth(row)==3));
        check(read.rows.stream().anyMatch(row->row.value(12).equals("503")&&row.error));
        check(read.rows.stream().anyMatch(row->row.value(12).equals("201")&&!row.error));
        reject(csv.replace("task,1,0,","task,1,1,"));
        reject(csv.replace("UPLOAD","user-input"));reject(csv.replace("libpulse_demo.so","/tmp/lib.so"));
        reject(csv.replace("native,4,3,","native,4,2,"));
        Files.writeString(folder.resolve("debug.csv"),csv);
        System.out.println("PASS: native hierarchy, counts, HTTP 503 + HTTPS 201 via loopback, payload exclusion, CSV validation");
    }
}
