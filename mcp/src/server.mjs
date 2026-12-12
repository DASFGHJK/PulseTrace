import {counters,kernelEvents,actions,methods,debugChain,debugEvents,httpSummary} from './debug.mjs';
import {McpServer} from '@modelcontextprotocol/sdk/server/mcp.js';
import {StdioServerTransport} from '@modelcontextprotocol/sdk/server/stdio.js';
import {z} from 'zod';
import {Sessions} from './store.mjs';
import {TraceError,overview,timeline,peaks,compare,hotspots,nativeEvents,page} from './metrics.mjs';

const store=new Sessions();
const server=new McpServer({name:'pulsetrace',version:'1.2.0'});
const session=z.string().min(1).max(120).describe('来自 pulsetrace_list 的文件名或 demo-so / demo-network / demo-debug / demo-kernel；示例不是用户数据。');
const n=z.number().int().nonnegative().max(Number.MAX_SAFE_INTEGER);
const pages={offset:n.default(0),limit:n.min(1).max(100).default(30)};
const filter={session,library:z.string().max(120).optional(),symbol:z.string().max(120).optional(),
  tid:n.positive().optional(),from_us:n.optional(),to_us:n.optional(),errors_only:z.boolean().default(false)};
function tool(suffix,description,shape,fn,readOnly=true){
  server.registerTool('pulsetrace_'+suffix,{
    description,inputSchema:z.strictObject(shape),
    annotations:{readOnlyHint:readOnly,destructiveHint:false,idempotentHint:true,openWorldHint:!readOnly}
  },async args=>{
    try{
      const data=await fn(args);
      const result=args.session?{session:args.session,example:args.session.startsWith('demo-'),...data}:data;
      return {content:[{type:'text',text:JSON.stringify(result)}],structuredContent:result};
    }catch(e){
      return {isError:true,content:[{type:'text',text:e instanceof TraceError?e.message:'操作失败，请检查流迹数据目录和权限。'}]};
    }
  });
}
tool('list','列出本机流迹 CSV 和独立演示数据，不读取手机。',{},()=>store.list());
tool('summary','会话类型、覆盖时间、收发统计，SO 调用/采样或联调概览。时间为相对时间。',{session},async a=>overview(await store.read(a.session)));
tool('timeline','按毫秒闭区间筛选活动、会话与流量；流量以采样终点为准。',{
  session,kind:z.enum(['all','activity','session','traffic']).default('all'),from_ms:n.optional(),to_ms:n.optional(),
  include_idle:z.boolean().default(true),...pages
},async a=>timeline(await store.read(a.session),a));
tool('peaks','按采样区间平均字节/秒排序，不等于瞬时峰值。',{
  session,direction:z.enum(['rx','tx','both']).default('both'),limit:n.min(1).max(50).default(5)
},async a=>peaks(await store.read(a.session),a));
tool('compare','对比两个同模式流量文件，以 current 减 baseline，不能推断应用身份。',{
  baseline:session,current:session
},async a=>({baseline:a.baseline,current:a.current,...compare(await store.read(a.baseline),await store.read(a.current))}));
tool('so_events','SO 时间线：按库、函数、线程、起点微秒或失败状态精确筛选。采样点没有时长和结果。',{
  ...filter,...pages
},async a=>{const s=await store.read(a.session);return {type:s.type,...page(nativeEvents(s,a),a.offset,a.limit)};});
tool('so_hotspots','SO 热点。实测提供耗时、P95、错误数；CPU 采样仅按 count 排序。',{
  ...filter,group_by:z.enum(['library','symbol','thread']).default('symbol'),
  sort:z.enum(['wall_us','cpu_us','count','errors','p95_us','max_us']).optional(),
  limit:n.min(1).max(100).default(15)
},async a=>hotspots(await store.read(a.session),a));
tool('debug_events','筛选应用导出的联调事件。时间按起点微秒，code 为原生结果码或 HTTP 响应码。',{
  ...filter,...pages,kind:z.enum(['task','native','http']).optional(),root_id:n.min(1).max(10000).optional(),
  code:z.number().int().min(-9999).max(9999).optional(),method:z.enum(methods).optional(),
  scheme:z.enum(['HTTP','HTTPS']).optional(),action:z.enum(actions).optional()
},async a=>debugEvents(await store.read(a.session),a));
tool('debug_chain','按联调事件编号查询祖先路径和同一根任务内的全部事件。',{
  session,id:n.min(1).max(10000),...pages
},async a=>debugChain(await store.read(a.session),a));
tool('kernel_events','查看应用主动导出的当前线程 CPU、上下文切换和缺页增量，按所选计数降序排列。',{
  ...filter,...pages,sort:z.enum(counters).default('kernel_us')
},async a=>kernelEvents(await store.read(a.session),a));
tool('http_summary','按协议、方法和操作汇总请求次数、响应码、应用收发字节及 P95。0 表示未记录响应码。',{
  session,...pages
},async a=>httpSummary(await store.read(a.session),a));
if(store.adb)tool('import_usb','用户确认后，将单台 USB 手机上手动导出至 Download 的流迹 CSV 复制到本机数据目录，按内容去重。',{
  type:z.enum(['network','so','debug']),copy:n.max(999).default(0).describe('0 为原文件，1 为文件名带 (1) 的副本。')
},a=>store.importUsb(a),false);
await server.connect(new StdioServerTransport());
