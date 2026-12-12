#pragma once
// Compile-time, first-party scopes. With PT_DIAGNOSTICS unset the three
// macros generate no recording code and do not evaluate their arguments.
#if defined(PT_DIAGNOSTICS) && PT_DIAGNOSTICS
#include "PulseSo.hpp"
#include <sys/resource.h>
#include <errno.h>
namespace ptdebug {
// Only the calling thread is sampled. Never substitute process-wide
// counters: parallel workers would be misattributed to this span.
struct Usage {
    int64_t counters[6]{};
    bool available=false;
    void capture(){
#ifdef RUSAGE_THREAD
        int saved=errno;
        struct rusage u{};
        if(getrusage(RUSAGE_THREAD,&u)==0){
            counters[0]=int64_t(u.ru_utime.tv_sec)*1000000+u.ru_utime.tv_usec;
            counters[1]=int64_t(u.ru_stime.tv_sec)*1000000+u.ru_stime.tv_usec;
            counters[2]=u.ru_nvcsw;
            counters[3]=u.ru_nivcsw;
            counters[4]=u.ru_minflt;
            counters[5]=u.ru_majflt;
            available=true;
        }
        errno=saved;
#endif
    }
    bool appendDelta(FILE* stream,const Usage& before)const{
        if(!available||!before.available)return true;
        for(int i=0;i<6;i++)
            if(before.counters[i]<0||counters[i]<before.counters[i])return true;
        for(int i=0;i<6;i++)
            if(fprintf(stream,",%lld",(long long)(counters[i]-before.counters[i]))<0)return false;
        return true;
    }
};
class Span;
class Book {
    friend class Span;
    FILE* stream;
    pthread_mutex_t lock=PTHREAD_MUTEX_INITIALIZER;
    int64_t origin=pulsetrace::micros(CLOCK_MONOTONIC);
    unsigned count=0,done=0;
    bool valid=true;
public:
    explicit Book(FILE* output):stream(output){valid=output&&origin>=0;}
    Book(const Book&)=delete;
    Book& operator=(const Book&)=delete;
    ~Book(){pthread_mutex_destroy(&lock);}
    // Call only after worker threads joined and every span ended.
    bool finish()const{return valid&&count&&count==done&&fflush(stream)==0&&!ferror(stream);}
};
class Span {
    inline static thread_local Span* current=nullptr;
    Span* previous;
    Book& book;
    const char* lib;
    const char* name;
    unsigned id,parent;
    uint64_t tid;
    int64_t start,cpu;
    Usage before;
    int items=-1,bytes=-1,code=0,produced=-1,outBytes=-1;
public:
    Span(Book& b,const char* l,const char* n,unsigned explicitParent=0)
        :previous(current),book(b),lib(l),name(n),tid(pulsetrace::currentTid()){
        pthread_mutex_lock(&b.lock);
        id=++b.count;
        parent=explicitParent?explicitParent:((current&& &current->book==&b)?current->id:0);
        if(id>10000||parent>=id)b.valid=false;
        pthread_mutex_unlock(&b.lock);
        current=this;
        before.capture();
        start=pulsetrace::micros(CLOCK_MONOTONIC);
        cpu=pulsetrace::micros(CLOCK_THREAD_CPUTIME_ID);
    }
    Span(const Span&)=delete;
    Span& operator=(const Span&)=delete;
    unsigned spanId()const{return id;}
    void input(int itemCount,int byteCount){items=itemCount;bytes=byteCount;}
    void result(int resultCode,int resultCount,int byteCount){
        code=resultCode;produced=resultCount;outBytes=byteCount;
    }
    ~Span(){
        int saved=errno;
        using namespace pulsetrace;
        int64_t stopCpu=micros(CLOCK_THREAD_CPUTIME_ID),end=micros(CLOCK_MONOTONIC);
        Usage after;after.capture();
        current=previous;
        pthread_mutex_lock(&book.lock);
        if(!validName(lib,true)||!validName(name,false)||!tid||start<book.origin||cpu<0||
           stopCpu<cpu||end<start||items< -1||bytes< -1||produced< -1||outBytes< -1||
           code< -9999||code>9999)book.valid=false;
        // Compact private bridge format. The Java SDK attaches a session and
        // reassigns ids without exposing pointers, return addresses or payloads.
        if(book.valid&&fprintf(book.stream,"%u,%u,%lld,%lld,%lld,%llu,%s,%s,%d,%d,%d,%d,%d",
           id,parent,(long long)(start-book.origin),(long long)(end-start),
           (long long)(stopCpu-cpu),(unsigned long long)tid,lib,name,items,bytes,
           code,produced,outBytes)<0)book.valid=false;
        if(book.valid&&(!after.appendDelta(book.stream,before)||fputc('\n',book.stream)==EOF))book.valid=false;
        ++book.done;
        pthread_mutex_unlock(&book.lock);
        errno=saved;
    }
};
}
#define PT_SCOPE(book,lib) ::ptdebug::Span pt_span_(book,lib,__func__)
#define PT_INPUT(count,bytes) pt_span_.input((count),(bytes))
#define PT_RESULT(code,count,bytes) pt_span_.result((code),(count),(bytes))
#else
#define PT_SCOPE(book,lib) ((void)0)
#define PT_INPUT(count,bytes) ((void)0)
#define PT_RESULT(code,count,bytes) ((void)0)
#endif
