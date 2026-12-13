# 应用联调 SDK · 1.2.0

**先看结果**：流迹 1.3.0 首页 → 应用联调 → 运行本机实测。旧版也可以从「SO 活动 → 应用联调 → 本机实测」进入。默认优先展示有内核计数的原生调用。点击 `pageAndWait`，查看 CPU、上下文切换、缺页，然后点「查看关联链」。在「全部」页点 `positiveCount`，可以对比 256、0 和 12 项输入的不同结果。点「环境」对比 API、ABI 与应用版本。只想看请求时选「请求样例 → 请求」。

这是编译时接入的调试 SDK。库名、函数名、任务边界和结果来自应用自身，资源计数来自当前线程的 [getrusage(RUSAGE_THREAD)](https://man7.org/linux/man-pages/man2/getrusage.2.html)。它不是内核探针，既没有 SO 注入，也没有修改 ROM、申请 Root 或加载 eBPF 程序。流迹的「筛选应用」只对原来的系统流量与活动统计生效，不给别的进程开启埋点。

## 一分钟验证

在完整源码或 SDK 压缩包的根目录执行，需要 JDK 17（含 keytool）、Bash、支持 C++17 的编译器，macOS 或 Linux：

```bash
bash tests/debug.sh
head -n 4 build/debug-example.csv
```

该脚本在本地临时目录编译 C++，用 JDK 的 HTTP 和 HTTPS 服务在 127.0.0.1 随机端口完成两次真实请求（503、201）。临时测试证书只在客户端的这一次连接上使用，退出时删除。断言导出不含请求地址、查询参数、头、收发正文的测试标记。脚本还测试录制关闭时宏不求值、无响应、重复关闭状态、非法字段和父子关系。10 条记录 = 1 个任务、7 个原生调用、2 个请求。桌面系统不支持线程资源计数时留空。

- [桌面测试](../tests/DebugTest.java) 包含可执行的请求记录和 CSV 写入代码。手机内置旧 21 列的回环样例，线程号已映射为 1、2；这不是手机上刚发生的请求。
- [Android 15 实测](../tests/kernel-selftest.csv) 是 27 列新格式。Android 版多一个 `pageAndWait` 自测函数，分配、访问并释放 256 KiB 普通堆内存，再请求休眠 2 ms。因分配器、计时精度和调度不同，计数会变化。空输入带来两条错误，并非两个独立故障。
- 将 `build/debug-example.csv` 发送到手机，用「应用联调 → 导入文件」选择，或复制到电脑端 `mcp/data/`。手机点「导出」会保存完整的 `PulseTrace-Debug.csv`，不是当前筛选的子集。

## 接入自有 Android 开发版

1. 把 [PulseDebug.java](../app/src/main/java/cn/pulsetrace/mobile/PulseDebug.java) 放到应用的 `src/debug/java/cn/pulsetrace/mobile/`，保留包声明。在同一任务中复用一个实例。API 与 ABI 取开发版自身的值，版本为 1 至 4 段数字。
2. 把 [PulseSpans.hpp](../app/src/main/cpp/PulseSpans.hpp) 和 [PulseSo.hpp](../app/src/main/cpp/PulseSo.hpp) 放在同一 include 目录。只给开发版的 C++ 编译单元定义 `PT_DIAGNOSTICS=1`。不定义或定义为 0 时，三个宏不执行，参数也不求值。`ptdebug::Book` 的创建与 JNI 导出代码也应限于调试构建。
3. [PulseWorkflow.cpp](../app/src/main/cpp/PulseWorkflow.cpp) 是可运行例子，显式开启了自测记录，不要将这个演示源文件直接放进生产构建。在需要测量的函数作用域内使用 `PT_SCOPE(trace,"libcompute.so")`。同一线程同一本 Book 自动关联父子；传入的库名须与开发者要标记的模块一致，不是系统自动解析的模块名。

```cpp
#define PT_DIAGNOSTICS 1
#include "PulseSpans.hpp"

int countPositive(ptdebug::Book& trace, const int* data, int n) {
    PT_SCOPE(trace, "libcompute.so");
    if (!data || n < 0 || n > 1000000) {
        PT_RESULT(-1, 0, 0);
        return -1;
    }
    PT_INPUT(n, n * int(sizeof(int)));
    int total = 0;
    for (int i = 0; i < n; ++i) total += data[i] > 0;
    PT_RESULT(0, total, int(sizeof(int)));
    return total;
}
```

`PT_INPUT` 的两个值是输入项数和输入字节数；`PT_RESULT` 依次是应用定义的结果码、结果项数、输出字节数。-1 可表示未知计数。不要把地址、身份编号或任意数据编码进计数。结果码范围 -9999 至 9999，0 表示成功。跨线程子任务可用 `ptdebug::Span` 的显式父编号构造，必须等工作线程退出后再结束父作用域。输出流由调用方持有；关闭所有作用域后调用 `Book::finish()` 并检查关闭流的结果。只有成功才把本次记录从 JNI 同步返回给 `nativeBlock`。不在后台扫描其他线程。

## Java 调用端

以下类可直接与 `PulseDebug.java` 一起编译。在应用自己的调试构建中传入已配置但尚未连接的 HTTPS GET 连接、同步 JNI 方法引用（返回已完成的 Book 字符串）和目标 Writer。此最小例子只读取响应状态，未读响应长度计为未知。包含请求体与响应体字节统计的完整例子见 `tests/DebugTest.java`。

```java
import cn.pulsetrace.mobile.PulseDebug;
import java.io.IOException;
import java.io.Writer;
import java.util.function.Supplier;
import javax.net.ssl.HttpsURLConnection;

final class AppReport {
    static void run(int api, String abi, String version, HttpsURLConnection connection,
                    Supplier<String> nativeRun, Writer output) throws IOException {
        PulseDebug sdk = new PulseDebug(api, abi, version);
        try (PulseDebug.Span task = sdk.task(null, PulseDebug.Action.SYNC)) {
            sdk.nativeBlock(task, nativeRun);
            connection.setRequestMethod("GET");
            try (PulseDebug.Span req = sdk.request(task, PulseDebug.Scheme.HTTPS,
                     PulseDebug.Method.GET, PulseDebug.Action.CHECK)) {
                int status = connection.getResponseCode();
                if (status >= 100) req.response(status, 0, -1);
            } finally {
                connection.disconnect();
            }
        } finally {
            sdk.finish().write(output);
        }
    }
}
```

对现有网络库，也可在业务层用 `request` 包住请求，在完成后调用 `response(status, sentBytes, receivedBytes)`。只需提供枚举和数值，记录器不接收 URL、Header、Cookie 或正文。HTTP 响应码 200–399 默认成功；关闭时没有响应码则为 0，标记失败。应用判断失败可主动调用 `fail()`。父任务不自动继承子任务错误。业务操作、同步归并和文件写入应放到工作线程；生产路径不依赖诊断是否成功。

## 数据与解释

- UTF-8 CSV、单会话、最多 10,000 条、6 MiB。新格式 27 列，兼容原 21 列。一个文件可包含多个根任务；ID 从 1 连续编号，父 ID 0 表示根，父 ID 必须更小。子区间包含于父区间；最大深度为 128。报告按开始时间排列，同一微秒内按编号排列。
- `start_us` 为相对微秒。JNI 块的起点以 Java 调用前时间近似对齐，不能用它推断精确的跨语言切换时间。`tid` 在 Java 事件中为 Java 线程 ID，在原生事件中为 OS 线程 ID；不要按两者相等来关联事件。以父子关系和根任务为准。
- `duration_us` 是经过时间，`cpu_us` 用线程 CPU 时钟。额外六列按顺序是 `user_us`、`kernel_us`、`voluntary_switches`、`involuntary_switches`、`minor_faults`、`major_faults`。仅在原生函数进、出两次线程计数都有效且未回退时填写。取样窗口和内核记账粒度不同，因此两种 CPU 时间不要求严格相等。零表示本次读数无变化，空表示没有数据；不以全进程计数替代缺失的线程计数。
- 这些指标都包含子调用及部分测量开销。父子不可累加。短函数可能接近计时分辨率，优先看较大业务单元。同属一个任务表示关联，不证明某个函数发起了该请求。应用字节数不等同于网络接口流量。
- 手动导出前检查静态标识。库名、函数名、线程 ID、API、ABI 和应用版本会随报告保存；导出不包含用户标识或绝对时间字段。
