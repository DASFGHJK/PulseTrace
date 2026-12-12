# 原生库事件和 CPU 采样

「SO 活动」是独立的数据页，不是监控页所选其他 App 的自动跟踪。普通 Android 使用情况权限不会给出应用内部的函数调用。这里有三种可验证的输入：

1. **本机实测**：流迹在自身进程运行 libpulse_demo.so，调用两个线程上的四个函数，记录 19 个完整作用域，包含一次特意触发的参数错误。这是功能验证，不是被筛选 App 的数据。
2. **有源码的应用**：在要观察的 C++ 函数中使用随附的计时头文件。它只记录声明的作用域。用应用自己的导出按钮将完成的 CSV 交给手机流迹或 MCP。
3. **已有开发性能报告**：将自己的 Simpleperf perf.data 转为 SO 采样 CSV。没有源代码埋点时可以看到 CPU 热点，但不可还原每次调用、参数、返回值、精确调用次数或函数时长。若没有符号，显示 unknown。

## 给自己的 C++ 库接入精确计时

将 [PulseSo.hpp](../app/src/main/cpp/PulseSo.hpp) 加入原生模块。参考 [PulseDemo.cpp](../app/src/main/cpp/PulseDemo.cpp) 的完整多线程实现。以下是独立的单线程接入函数，可将其加入你自己的库，向它传入已在应用私有目录中打开的空文件流：

```cpp
#include "PulseSo.hpp"

static bool calculate(pulsetrace::Session& run, int size, long long* result) {
    pulsetrace::Scope event(run, "libcompute.so", __func__);
    if (size < 1 || size > 1000000 || !result) {
        event.fail();
        return false;
    }
    *result = 0;
    for (int i = 0; i < size; ++i) *result += i;
    return true;
}

bool writeProfile(FILE* output) {
    if (!output) return false;
    pulsetrace::Session run(output);
    long long number = 0;
    bool valid = calculate(run, 10000, &number);
    return run.finish() && valid && number == 49995000;
}
```

- 每次记录新建一个空文件和 Session。跨线程共享同一 Session，等所有函数作用域退出、工作线程 join 后调用 finish，再由调用方关闭流。finish 或 fclose 失败则不要导出该文件。支持最多 20,000 个事件。运行期开销包括两种时钟、格式化和互斥写入，尤其会影响极短函数；请优先标记业务边界。
- 库名与函数标识限 120 个 ASCII 字符，以字母、数字或下划线开头，后续可包括点、冒号、加号、美元符、波浪线、短横线。库名以 .so 结束。建议用固定名称，不传用户数据或函数参数。事件按照作用域返回时写入，查看器按起始时间排序。
- status=ok/error 由调用方标注；非零错误路径需显式调用 fail。耗时是相对单调时钟值，cpu_us 为当前线程消耗的 CPU 时间。等待、调度和嵌套调用都会影响解释。发生崩溃或没有正常退出的作用域不会自动生成完整记录。

## 转换已有的 Simpleperf 文件

在项目根目录，设置 ANDROID_NDK_HOME 指向 NDK r27d。无需连接手机。只读取已有的本地性能文件：

```bash
python3 tools/convert_simpleperf.py perf.data
```

默认写到 mcp/data/PulseTrace-SO.csv，不覆盖已有文件。可用 --out 指定新文件。含多个进程的报告请指定 --pid，多个采样事件请指定 --event；不支持多进程混合统计。转换只保留用户态、映射到 .so 的当前采样叶帧，不读取参数或调用栈。首个命中为相对零点。格式受限的符号会被改写并附上短摘要，避免重载函数同名。这里只统计样本命中比例，不按 CPU 周期加权。[Android NDK Simpleperf 文档](https://developer.android.com/ndk/guides/simpleperf)

## 统一文件格式

```csv
start_us,duration_us,cpu_us,tid,library,symbol,status
```

UTF-8，时间单位为微秒。单文件只允许 ok/error 实测，或 sample 采样。采样的 duration_us 和 cpu_us 必须留空。手机导入与 MCP 均支持此格式。文件只记录库名、符号标识、线程号、时序和结果；不能通过其中的线程号推断另一份流量记录一定来自相同应用。
