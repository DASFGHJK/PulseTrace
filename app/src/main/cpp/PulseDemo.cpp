#include "PulseSo.hpp"
#ifdef __ANDROID__
#include <jni.h>
#endif
using namespace pulsetrace;
static constexpr const char* library="libpulse_demo.so";

static uint32_t checksum(Session& s,uint32_t seed,int rounds) {
    Scope scope(s,library,__func__);
    if(rounds<=0){scope.fail();return 0;}
    for(int i=0;i<rounds;i++) {
        seed^=seed<<13;seed^=seed>>17;seed^=seed<<5;
    }
    return seed;
}
static void pauseFrame(Session& s) {
    Scope scope(s,library,__func__);
    timespec interval{0,2000000};
    if(nanosleep(&interval,nullptr)!=0)scope.fail();
}
static void* renderFrames(void* input){
    auto& s=*static_cast<Session*>(input);
    Scope outer(s,library,__func__);
    volatile uint32_t value=93;
    for(int i=1;i<=12;i++){
        value=checksum(s,value,i*75000);
        if(i%3==0)pauseFrame(s);
    }
    // Exercise one real validation error. The viewer labels this run as a self-test.
    value=checksum(s,value,0);
    return nullptr;
}
static bool run(FILE* f) {
    Session s(f);
    {
        Scope main(s,library,"run");
        pthread_t worker{};
        if(pthread_create(&worker,nullptr,renderFrames,&s)!=0)return false;
        pthread_join(worker,nullptr);
    }
    return s.finish();
}
#ifdef __ANDROID__
extern "C" JNIEXPORT jstring JNICALL
Java_cn_pulsetrace_mobile_SoActivity_captureDemo(JNIEnv* env,jclass) {
    char data[8192]={};
    FILE* f=fmemopen(data,sizeof(data)-1,"w");
    if(!f)return nullptr;
    bool ok=run(f);
    if(fclose(f)!=0 || !ok)return nullptr;
    return env->NewStringUTF(data);
}
#else
int main(){return run(stdout)?0:1;}
#endif
