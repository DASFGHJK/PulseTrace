import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,readFile,rm} from 'node:fs/promises';
import os from 'node:os';
import path from 'node:path';
import {Sessions} from '../src/store.mjs';
import {decode,overview,hotspots,nativeEvents,timeline} from '../src/metrics.mjs';
import {debugEvents,debugChain,httpSummary,kernelEvents,DEBUG} from '../src/debug.mjs';

const fixture=await readFile(new URL('../../app/src/main/res/raw/debug_example.csv',import.meta.url),'utf8');
const session=await new Sessions().read('demo-debug');
const load=s=>decode(Buffer.from(s));
function change(id,field,str){
  return fixture.split('\n').map(line=>{
    const a=line.split(',');
    if(+a[1]===id)a[DEBUG.split(',').indexOf(field)]=str;
    return a.join(',');
  }).join('\n');
}
test('联调：顺序、父子关系、筛选、翻页、原生热点',()=>{
  const info=overview(session);
  assert.equal(info.calls,7);assert.equal(info.requests,2);assert.equal(info.errors,3);
  assert.equal(info.environment.abi,'host');
  const page=debugChain(session,{id:7,limit:2});
  assert.deepEqual(page.path,[1,3,6,7]);assert.equal(page.matches,10);assert.equal(page.next_offset,2);
  assert.equal(page.focus.code,-2);assert.equal(page.focus.items,0);
  assert.equal(debugEvents(session,{code:-2,kind:'native'}).matches,2);
  assert.equal(debugEvents(session,{symbol:'positiveCount',errors_only:true}).matches,1);
  assert.equal(debugEvents(session,{scheme:'HTTPS',method:'POST',action:'UPLOAD'}).items[0].id,10);
  assert.equal(debugEvents(session,{from_us:page.focus.start_us,to_us:page.focus.start_us}).items.some(r=>r.id===7),true);
  assert.equal(hotspots(session).matched_events,7);
  assert.equal(nativeEvents(session,{errors_only:true}).length,2);
  assert.throws(()=>timeline(session));
  assert.throws(()=>debugChain(session,{id:11}));
  assert.throws(()=>httpSummary({type:'samples',rows:[]}));
});
test('回环请求：字节方向、响应、P95、缺失值、无响应',()=>{
  const group=httpSummary(session).items.find(g=>g.method==='POST');
  assert.equal(group.scheme,'HTTPS');assert.deepEqual(group.codes,{'201':1});
  assert.equal(group.sent_bytes,19);assert.equal(group.received_bytes,19);
  assert.equal(group.p95_us,debugChain(session,{id:10}).focus.duration_us);
  const altered=load(change(2,'input_bytes','').replace(',503,',',0,'));
  const fail=httpSummary(altered).items.find(g=>g.method==='GET');
  assert.equal(fail.sent_bytes,null);assert.equal(fail.errors,1);assert.deepEqual(fail.codes,{'0':1});
});
test('不同根的事件不合并；ID 独立于 CSV 行号',()=>{
  const lines=change(10,'parent_id','0').trim().split('\n');
  const two=load([lines.shift(),...lines.reverse()].join('\r\n'));
  assert.equal(overview(two).roots,2);
  assert.equal(debugChain(two,{id:2}).matches,9);
  assert.equal(debugChain(two,{id:10}).matches,1);
});
test('拒收父级越界、混合环境、未知字段、代码异常和非规范标识',()=>{
  for(const [id,name,value] of [[2,'parent_id','10'],[1,'duration_us','1'],[3,'parent_id','2'],[4,'id','3'],
    [7,'version','1.3.0'],[1,'abi','x86'],[3,'symbol','=bad'],[4,'library','dir/path.so'],[6,'status','ok'],
    [2,'action','USER_DATA'],[5,'items','-1'],[3,'code','-010'],[5,'cpu_us',''],[8,'result_count','2147483648'],
    [2,'code','999'],[2,'symbol','not_allowed'],[1,'input_bytes','0'],[10,'scheme','https://test']]){
    assert.throws(()=>load(change(id,name,value)),name);
  }
});
test('文件种类需匹配；用户导出不冒充 demo',async t=>{
  const root=await mkdtemp(path.join(os.tmpdir(),'pulse-debug-'));
  t.after(()=>rm(root,{recursive:true,force:true}));
  const local=new Sessions(root,'');
  await assert.rejects(local.save(Buffer.from(fixture),'so'));
  await assert.rejects(local.save(Buffer.from(fixture),'network'));
  const file=await local.save(Buffer.from(fixture),'debug');
  assert.equal(file.records,10);assert.equal(file.type,'debug');
  assert.deepEqual(await local.read(file.session),session);
});

test('内核计数：同线程增量、指标排序、区分缺失与零、拒绝部分字段',async()=>{
  const d=await new Sessions().read('demo-kernel');
  const got=kernelEvents(d,{sort:'voluntary_switches',symbol:'pageAndWait'});
  assert.equal(got.matches,1);
  const r=got.items[0];
  assert.equal(r.voluntary_switches,1);assert.equal(r.involuntary_switches,0);
  assert.equal(r.major_faults,0);assert.equal(r.minor_faults,65);
  assert.equal(r.kernel_us,89);assert.equal(r.user_us,0);
  assert.deepEqual(debugChain(d,{id:r.id}).path,[1,2,3]);
  assert.equal(kernelEvents(d,{errors_only:true}).matches,2);
  assert.equal(kernelEvents(session).matches,0);
  assert.throws(()=>kernelEvents(d,{sort:'foo'}));
  const csv=await readFile(new URL('../../tests/kernel-selftest.csv',import.meta.url),'utf8');
  assert.throws(()=>load(csv.replace(',65,0',',,0')));
  assert.throws(()=>load(csv.replace(',65,0',',-1,0')));
  assert.throws(()=>load(csv.replace(',,,,,,','1,1,1,1,1,1,1')));
});
