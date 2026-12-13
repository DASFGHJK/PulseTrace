# 流迹 / PulseTrace 1.3.0

原生 Android 流量统计。Android 10（API 29）起，目标 API 35。仅用 Android 公共接口。没有第三方运行库，不需要 Root、VPN、安装证书或无障碍权限。应用自身未声明联网权限。

## 1.3.0：监控台、热点与联调界面

[下载 Android APK](https://github.com/DASFGHJK/PulseTrace/releases/download/v1.3.0/PulseTrace-1.3.0.apk) · [发布说明与完整源码](https://github.com/DASFGHJK/PulseTrace/releases/tag/v1.3.0) · [SDK 接入](docs/debug.md) · [本地 MCP](mcp/README.md)

<p>
  <img src="docs/images/v13-dashboard.png" width="31%" alt="整机监控的速率趋势与用量">
  <img src="docs/images/v13-hotspots.png" width="31%" alt="深色模式下按调用次数排序的 SO 热点">
  <img src="docs/images/v13-counters.png" width="31%" alt="按用户态 CPU 排序的应用联调内核计数">
</p>

- **监控台**：在速率曲线下方直接打开「SO 活动」或「应用联调」。右上角眼睛图标切换隐私遮罩，问号打开使用说明。跟随 Android 系统明暗主题。
- **SO 活动**：打开「运行本机实测」或「打开 SO 报告」，点列表右上方排序项切换累计耗时、调用次数、P95 或错误次数。条长表示相对当前最大值，不是百分比。CPU 采样仍按命中数展示。
- **应用联调**：点「运行本机实测 → 内核」。四列分别显示用户态 CPU、内核态 CPU、主动 / 被动切换、次缺页 / 主缺页。点「时间顺序」切换指标排序，点行看详情与关联链。搜索框可用 #编号 精确查找，导出保留完整报告。
- **小屏与横屏**：短屏自动收起统计卡片；横屏并排显示搜索与分类。键盘弹出时优先保留搜索结果。旋转和系统深浅色切换保留报告、查询与排序选择。

**验证**：Android 15、arm64-v8a 模拟器，从 1.2.0 覆盖升级，实测整机收发趋势、应用筛选、19 次原生调用、9 条联调事件（含 8 条内核计数），完成导出、手机重新导入和 MCP 解析。另测 320 dp 宽、1.3 倍字体与横屏输入。四种 ABI 的原生库、权限和签名证书与 1.2.0 相同。实体手机未验证。

## 1.2.0：应用联调与线程内核计数

[安装包及下载](https://github.com/DASFGHJK/PulseTrace/releases/latest) · [调试 SDK 接入](docs/debug.md) · [本地 MCP](mcp/README.md) · [Android 实测 CSV](tests/kernel-selftest.csv)

1. 手机「SO 活动 → 应用联调 → 本机实测」。优先进入「内核」页，点 pageAndWait 看当前线程用户态与内核态 CPU、主动与被动切换、次缺页与主缺页，点「查看关联链」回到任务。
2. 「全部 / 原生 / 失败」查看调用关系、输入与结果项数、字节数和结果码。「请求样例 → 请求」查看桌面回环测试中的 HTTP 503、HTTPS 201，非手机现场联网。「环境」对比 API、ABI 和版本。
3. 「导入文件」分析自己开发版导出的联调报告。调试 SDK 在标记的函数边界读取当前线程的 getrusage 计数，不注入进程、不加载内核程序，不拦截 TLS 明文。「筛选应用」的系统计量不产生其他应用的函数级数据。
4. MCP 提供 11 个本地分析工具，另有可选 USB 导入。已在 Android 15 ARM64 模拟器从 1.1.0 升级，9 条事件中 8 条含内核计数；导出后由手机和 MCP 分别重新读回。尚未在实体机验证。

<p>
  <img src="docs/images/kernel.png" width="29%" alt="线程内核计数">
  <img src="docs/images/kernel-detail.png" width="29%" alt="pageAndWait 的资源增量">
  <img src="docs/images/requests.png" width="29%" alt="桌面回环测试的收发和状态">
</p>

## 1.1.0：SO 活动和配套 MCP

- 手机「SO 活动」→「本机实测」运行内置原生库。选择「函数热点」或「调用时间线」，按库名、函数或线程筛选。点击行查看微秒计时、CPU 耗时、错误和 P95。
- 其他应用的函数数据需来自该应用开发版的 [C++ 埋点或已有 Simpleperf 报告](docs/native.md)。直接导入 SO CSV。流量权限本身只能看网络统计和系统活动，不能自动获得其他进程的原生调用。
- [配套本地 MCP](mcp/README.md)：该版本有 7 个分析工具和 1 个可选的 USB 导入工具。流量与 SO 分开记录和分析。默认仅读取本地文件，不主动读取手机。
- [最新测试 APK](https://github.com/DASFGHJK/PulseTrace/releases/latest) · [原生计时头文件](app/src/main/cpp/PulseSo.hpp) · [多线程自测实现](app/src/main/cpp/PulseDemo.cpp)

<p>
  <img src="docs/images/so-hotspots.png" width="29%" alt="Android 15 原生库实测热点">
  <img src="docs/images/so-timeline.png" width="29%" alt="按函数名选择后的调用时间线">
  <img src="docs/images/so-detail.png" width="29%" alt="耗时、CPU 和 P95 详情">
</p>

**实测（1.1.0）**：Android 15 ARM64 模拟器上从 1.0.0 升级，运行内置原生库并导出 [19 条真实计时记录](tests/native-selftest.csv)。MCP 通过模拟器 ADB 适配器读回，识别出 2 个线程、4 个函数、1 次特意触发的输入校验失败。checksum 的 13 次调用累计耗时 11,586 µs，CPU 10,265 µs；不同设备的耗时会变化。另用 [AOSP 的 Simpleperf 测试数据](https://android.googlesource.com/platform/system/extras/+/refs/heads/main/simpleperf/testdata/perf_display_bitmaps.data) 验证离线转换，Android 查看器和 MCP 均读到 338 个用户态 SO 采样点，涉及 16 个库、6 个线程。尚未在实体手机验证。

### 快速验证 MCP

Node.js 22+，在项目根目录运行：

```bash
cd mcp
npm ci --ignore-scripts --no-audit --no-fund
npm run smoke
npm test
```

若想注册到 Codex，继续运行 `bash add-to-codex.sh`。要导入下载目录中由用户导出的默认文件，改用 `bash add-to-codex.sh --usb`。不要同时执行两条注册命令。只运行自检不会修改客户端配置。

## 手机流量监控

1. 安装 APK，打开「流迹」。默认整机模式只读收发计数。点「筛选应用」可按名称或包名选择一个手机桌面可启动的 App。选择后不会自动采集。
2. 点「开启监控」，允许可见的前台服务通知。单应用模式还需在「使用情况访问权限」中允许流迹。授权返回后再点开启。
3. 等待「基线已就绪」，再切换到目标应用操作。应用活动约每秒读取；单应用网络用量约每 16 秒查询一次。建议操作结束后等下一次完整统计，再用通知栏或应用内按钮停止。短会话可能只有活动记录。
4. 「流量明细」按方向、网络类型、系统记账状态、按量计费维度展示。不同维度有重叠。「追踪日志」可看流量、活动或会话，点行看毫秒偏移与字节、包数。「全部」过滤零增量，点「流量」可查看所有采样区间。
5. 停止后点「导出 CSV」，手动选择保存位置。「追踪日志 → 清空」清除内存记录，不影响导出文件。切换目标或重新开启会提示先导出。划走任务会结束前台服务；进程被系统回收时未导出的记录会丢失。

## 采集边界

- 整机模式：TrafficStats ｜约每秒一次。非移动用量为总量减移动用量，包含 Wi-Fi、以太网等，未把它标为 Wi-Fi。使用单调时钟计算速率。
- 单应用模式：NetworkStatsManager.querySummary 分别读取 Wi-Fi 和移动网络的系统汇总。Android 返回的汇总可能涉及同一用户下的多个 UID，立即过滤后才累计或记录。若 UID 共享或归属不明，则只记录选定包名的公开事件，不将混合流量归给某个应用。应用移除或 UID 变化时停止。
- 只展示相对基线的计数增量。速率是两次读取之间的均值，不是单次请求带宽。AOSP 对短时间内的连续查询有限流，约 16 秒为本软件的选择，不是系统对更新频率的保证。厂商、电源策略、系统修订或延迟记账会影响时间归属；老流量可能在会话内补记，末段也可能尚未入账。破折号表示暂无可确认的读数。连续返回相同计数时零增量不等于该期间绝对没有网络活动。
- 应用事件：UsageStatsManager。Android 15 起优先按包名与事件类型请求；Android 10–14 在内存中精确匹配包名后再记录。可见事件包括页面进入前台、暂停、停止可见，前台服务启停、交互标记、快捷方式与待机分组变化；具体取决于系统。页面切换也会触发事件，不等同于应用一定退出。不会读取互动内容或内部函数、请求地址、报文、凭据。
- 「隐私遮罩」（首页眼睛图标）隐藏主页面目标名称、图标和包名，并对当前窗口设置 FLAG_SECURE。主动打开选择器仍能看见应用列表。前台通知始终标明正在统计及停止入口。没有后台自启或检测规避。
- 每会话最后 14,400 条记录留在内存，图表显示最近 60 个采样区间，每个日志筛选显示最近 500 条。滚动移除旧记录不清零会话总量。导出包含内存中的所有类别（不是只导出屏幕筛选结果）。CSV 为带 BOM 的 UTF-8，19 列，elapsed_ms 是相对会话起点毫秒，interval_ms 是本次采样时长。每个 traffic 行是该区间增量，时间戳对应区间终点。空字段表示不适用或不可用；不含应用名、包名、UID 和绝对日期。

## 构建与自测

macOS / Linux：JDK 17、Android SDK Platform 35、Build-Tools 35.0.0、NDK r27d（27.3.13750724）、zip 和 Bash。设置 ANDROID_HOME 指向 SDK、JAVA_HOME 指向 JDK；非标准安装路径还要设置 ANDROID_NDK_HOME，进入项目目录后执行：

```bash
bash test.sh
bash build-local.sh
adb install -r build/local/PulseTrace.apk
```

完整自测还需支持 C++17 的主机编译器（默认 c++）和 JDK 17 自带的 keytool。构建脚本不依赖 Gradle 下载，依次使用 aapt2、NDK Clang、javac、d8、zipalign、apksigner。首次构建会在项目目录生成开发测试签名 local-test.p12，默认测试口令为 android，别名 pulse；可设置 PULSE_KEYSTORE 和 PULSE_KEY_PASS 选择自己的同别名密钥。预装测试 APK 和新建密钥签名不同，不能直接覆盖更新；先导出记录。交付包不附私钥。

也可用 Android Studio 导入，AGP 8.9.2，Gradle 8.11.1；此路径未做构建验证。已实测的是 build-local.sh。

## 实测记录（1.0.0 流量回归基准）

Android 15 / arm64-v8a 模拟器，显示分辨率 1080×2280。先后打开两个独立测试应用，选择其中一个。目标两次进入、暂停、不可见，得到 6 条活动；另一个应用及系统设置的活动未写入。约 73 秒会话导出 4 个完整区间，下载 297352 字节、上传 10352 字节，与目标 UID 的前后系统计数差一致。第二个区间中另一应用传输了数据，目标仍为 0。详见 tests/android15.csv。全机模式、通知栏停止、清空、CSV 保存、隐私窗口标志均已检查。未做实体机或各厂商省电策略兼容性测试。

## 接口说明

- [TrafficStats](https://developer.android.com/reference/android/net/TrafficStats)
- [NetworkStatsManager](https://developer.android.com/reference/android/app/usage/NetworkStatsManager)
- [UsageEvents.Event](https://developer.android.com/reference/android/app/usage/UsageEvents.Event)
- [前台服务类型](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [AOSP NetworkStatsService 采样限流](https://android.googlesource.com/platform/packages/modules/Connectivity/+/c62261f140/service-t/src/com/android/server/net/NetworkStatsService.java)
