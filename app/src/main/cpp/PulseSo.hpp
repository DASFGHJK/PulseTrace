#pragma once
// Source-level, opt-in timings. Construct Session on a new, writable stream, join
// all workers before destroying it, then close the stream in the caller.
#include <stdio.h>
#include <time.h>
#include <stdint.h>
#include <unistd.h>
#include <pthread.h>
#include <string.h>

namespace pulsetrace {
inline int64_t micros(clockid_t clock) {
    timespec ts{};
    if(clock_gettime(clock,&ts)!=0) return -1;
    return int64_t(ts.tv_sec)*1000000+ts.tv_nsec/1000;
}
inline uint64_t currentTid() {
#ifdef __APPLE__
    uint64_t n=0; pthread_threadid_np(nullptr,&n); return n;
#else
    return uint64_t(gettid());
#endif
}
inline bool validName(const char* s,bool library) {
    if(!s || !*s) return false;
    size_t n=strlen(s);
    if(n>120 || (library && (n<4 || strcmp(s+n-3,".so")!=0))) return false;
    for(size_t i=0;i<n;i++){
        char c=s[i];
        if((c>='A'&&c<='Z')||(c>='a'&&c<='z')||c=='_'||(c>='0'&&c<='9')) continue;
        if(i && strchr(".:+$~-",c))continue;
        return false;
    }
    return true;
}
class Session {
    friend class Scope;
    FILE* const out;
    const int64_t origin;
    pthread_mutex_t mutex=PTHREAD_MUTEX_INITIALIZER;
    int rows=0;
    bool good;
    void record(int64_t start,int64_t duration,int64_t cpu,uint64_t tid,
                const char* lib,const char* sym,bool success) {
        pthread_mutex_lock(&mutex);
        if(rows>=20000 || !validName(lib,true) || !validName(sym,false) ||
           start<origin || duration<0 || cpu<0 || !tid) good=false;
        if(good) {
            good=fprintf(out,"%lld,%lld,%lld,%llu,%s,%s,%s\n",
                (long long)(start-origin),(long long)duration,(long long)cpu,
                (unsigned long long)tid,lib,sym,success?"ok":"error")>0;
            rows++;
        }
        pthread_mutex_unlock(&mutex);
    }
public:
    explicit Session(FILE* stream):out(stream),origin(micros(CLOCK_MONOTONIC)),
        good(stream && origin>=0 && fprintf(stream,
            "start_us,duration_us,cpu_us,tid,library,symbol,status\n")>0) {}
    Session(const Session&)=delete;
    Session& operator=(const Session&)=delete;
    ~Session(){pthread_mutex_destroy(&mutex);}
    // Call after all scopes have ended; discard the export on false.
    bool finish() const {return good && rows>0 && fflush(out)==0 && !ferror(out);}
};
class Scope {
    Session& owner;
    const char *lib,*sym;
    uint64_t tid;
    int64_t start,cpu;
    bool success=true;
public:
    // Supply stable identifiers, not runtime arguments or user data.
    Scope(Session& s,const char* library,const char* function):owner(s),lib(library),
        sym(function),tid(currentTid()),start(micros(CLOCK_MONOTONIC)),cpu(micros(CLOCK_THREAD_CPUTIME_ID)) {}
    Scope(const Scope&)=delete;
    Scope& operator=(const Scope&)=delete;
    void fail(){success=false;}
    ~Scope(){
        int64_t endCpu=micros(CLOCK_THREAD_CPUTIME_ID),end=micros(CLOCK_MONOTONIC);
        owner.record(start,end-start,cpu<0?-1:endCpu-cpu,tid,lib,sym,success);
    }
};
}
