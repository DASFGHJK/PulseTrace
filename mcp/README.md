# PulseTrace MCP · 1.2.0

一个本地 stdio 服务，使用官方 Model Context Protocol TypeScript SDK。它只分析手动导出的文件，不读取其他应用的内存，不启动设备上的监控服务。默认不连接手机、不监听网络端口。MCP 客户端会取得工具调用的结果；如使用云模型，请自行选择提供哪些报告。

## 连接 Codex

在仓库根目录用 Node.js 22+：

```bash
cd mcp
npm ci --ignore-scripts --no-audit --no-fund
npm test
npm run smoke
bash add-to-codex.sh
```

最后一条命令仅在你执行时才写入当前用户的 Codex 配置，不覆盖同名服务。需要 USB 导入时，最后一条改为 `bash add-to-codex.sh --usb`，要求已安装 adb。注册后打开新会话。移除：`codex mcp remove pulsetrace`。其他 MCP 客户端可用 `npm run config --silent` 输出按当前机器生成的绝对路径 JSON。手动验证进程用 `node src/server.mjs`，它等待 MCP 消息而不是终端菜单，运行测试用 `npm run smoke`。

## 用自己的导出数据

- 流量：手机「停止监控 → 导出 CSV」。SO：「SO 活动 → 导出 CSV」导出本次文件的全部事件。联调：「SO 活动 → 应用联调 → 导出」。三类报告独立，不会假定时间起点或应用相同。
- 把文件放到 `mcp/data/`，或在启动服务前设置 `PULSETRACE_DIR`。支持中英文文件名、数字、下划线、括号、空格、点和短横线，扩展名为小写 .csv。一次文件对应一次会话。目录不递归。流量与 SO 每份上限 8 MiB，20,000 条记录。联调每份上限 6 MiB，10,000 条。不要放其他文件。
- 可选 USB：仅当服务进程的 `PULSETRACE_ADB` 是 adb 绝对路径时启用。用户在已授权的唯一 USB 手机的 Download 目录手动导出后，调用 `pulsetrace_import_usb`，用 type=so、network 或 debug；copy=0 分别指 PulseTrace-SO.csv、PulseTrace.csv 或 PulseTrace-Debug.csv，copy=1 指带「 (1)」副本。校验后按内容去重，返回本机 session 文件名。没有任意命令、文件路径或网络设备参数。
- 文件名和库/函数名称会出现在工具结果中。个人数据目录被 Git 忽略。服务不会主动上传数据。demo-network、demo-so、demo-debug、demo-kernel 是独立测试文件，不是用户手机记录。

## 工具

| 名称 | 参数与输出 |
| --- | --- |
| pulsetrace_list | 本地文件名、内置样例、USB 启用状态 |
| pulsetrace_summary | session；时间覆盖、字节与包数，SO 调用/命中，或联调环境、事件数、kernel_records |
| pulsetrace_timeline | session、kind、from_ms、to_ms、include_idle、offset、limit；按事件时间或流量区间终点筛选 |
| pulsetrace_peaks | session、direction=rx/tx/both、limit；按区间平均 B/s 排序 |
| pulsetrace_compare | baseline、current；后者减前者。对比完整区间总量与区间加权平均速率 |
| pulsetrace_so_events | session、library、symbol、tid、from_us、to_us、errors_only、offset、limit |
| pulsetrace_so_hotspots | session、同上条件以及 group_by=symbol/library/thread、sort=wall_us/cpu_us/count/errors/p95_us/max_us、limit |
| pulsetrace_debug_events | session、kind=task/native/http、root_id、code、scheme、method、action、库名、函数、线程、时间、错误和分页 |
| pulsetrace_debug_chain | session、id、offset、limit；返回祖先路径 path、选中事件 focus、同一根任务的记录 |
| pulsetrace_kernel_events | session、library、symbol、tid、from_us、to_us、errors_only、offset、limit、sort=user_us/kernel_us/voluntary_switches/involuntary_switches/minor_faults/major_faults，降序 |
| pulsetrace_http_summary | session、offset、limit；协议、方法、操作分组，响应码分布、应用收发字节、失败数、P95、最大耗时 |
| pulsetrace_import_usb | 可选，type=so/network/debug、copy=0…999。仅复制手机手动导出的三类 CSV |

联调的内核增量只来自报告中的原生记录，缺失时不会代入 0。线程 CPU 时钟和资源计数来自不同读数，不要求相等。SO 热点工具也能读取联调文件中的原生子集。HTTP 状态 0 表示未记录响应码，收发任一方向缺测则该方向汇总为 null。

时间过滤包含边界；SO 过滤按事件开始时间，库名和函数名精确匹配。分页默认 30 条，继续时传入 next_offset。P95 为排序后第 ceil(0.95 × n) 项。实测是包含子调用的耗时，采样是叶帧命中数，不代表调用次数。不同长度的会话建议对比速率，不直接比较总量。

## 可以直接问

- 在 demo-kernel 里按次缺页次数排序，显示 pageAndWait 的线程计数并查看事件 3 的调用链。不要累加父子计数。
- 在 demo-debug 里找到 HTTP 503 的任务，列出关联的原生函数，区分输入错误与网络响应。

- 列出流迹文件，只看真实文件，别用 demo。
- 分析 demo-so，按线程列出耗时，找出失败的函数和 P95。
- 用 demo-network 看下载峰值在哪个区间，列出活动事件并标明未覆盖时间。
- 把最近一次手动导出的 PulseTrace-SO.csv 从 USB 导入，先按库、再按函数分析。只在已启用 USB 工具时使用。
