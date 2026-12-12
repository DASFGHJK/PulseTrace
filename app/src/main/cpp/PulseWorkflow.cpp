// This is the explicitly triggered self-test library, not a global build flag.
#define PT_DIAGNOSTICS 1
#include "PulseSpans.hpp"
#ifdef __ANDROID__
#include <jni.h>
#include <stdlib.h>
#endif
namespace {
using ptdebug::Book;
constexpr const char* lib="libpulse_demo.so";
#ifdef __ANDROID__
// Small, visible self-test only. Touch ordinary heap memory and yield once;
// the actual number of faults/switches depends on allocator and scheduler.
void pageAndWait(Book& trace){
    PT_SCOPE(trace,lib);
    constexpr int bytes=256*1024;
    auto* data=static_cast<unsigned char*>(malloc(bytes));
    if(!data){PT_RESULT(-1,0,0);return;}
    volatile unsigned char* touch=data;
    for(int i=0;i<bytes;i+=4096)touch[i]=1;
    free(data);
    timespec delay{0,2000000};
    int result=nanosleep(&delay,nullptr);
    PT_RESULT(result,0,0);
}
#endif
int positiveCount(Book& trace,const int* input,int size){
    PT_SCOPE(trace,lib);
    PT_INPUT(size,size*int(sizeof(int)));
    if(!size){PT_RESULT(-2,0,0);return -2;}
    int found=0;
    for(int k=0;k<size;++k)found+=input[k]>0;
    PT_RESULT(0,found,int(sizeof(int)));
    return found;
}
int reduceBatch(Book& trace,const int* input,int size){
    PT_SCOPE(trace,lib);
    PT_INPUT(size,size*int(sizeof(int)));
    int count=positiveCount(trace,input,size);
    PT_RESULT(count<0?count:0,count<0?0:count,count<0?0:int(sizeof(int)));
    return count;
}
bool workflow(FILE* output){
    Book trace(output);
    int input[256];
    for(int k=0;k<256;++k)input[k]=k%3-1;
    {
        PT_SCOPE(trace,lib);
        PT_INPUT(256,sizeof(input));
#ifdef __ANDROID__
        pageAndWait(trace);
#endif
        int a=reduceBatch(trace,input,256);
        int b=reduceBatch(trace,input,0);
        int c=reduceBatch(trace,input,12);
        // The input validation failure is handled, so the root itself succeeds.
        PT_RESULT((a==85&&b==-2&&c==4)?0:-1,a+c,2*int(sizeof(int)));
    }
    return trace.finish();
}
}
#ifdef __ANDROID__
extern "C" JNIEXPORT jstring JNICALL
Java_cn_pulsetrace_mobile_DebugActivity_nativeWorkflow(JNIEnv* e,jclass){
    char data[4096]={};
    FILE* f=fmemopen(data,sizeof(data)-1,"w");
    if(!f)return nullptr;
    const bool ok=workflow(f);
    if(fclose(f)||!ok)return nullptr;
    return e->NewStringUTF(data);
}
#else
int main(){return workflow(stdout)?0:1;}
#endif
