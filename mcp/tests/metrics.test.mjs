import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,rm,writeFile,symlink} from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';
import {Sessions} from '../src/store.mjs';
import {decode,overview,peaks,timeline,compare,hotspots,nativeEvents,SO,NET} from '../src/metrics.mjs';

const store=new Sessions();
const net=await store.read('demo-network');
const native=await store.read('demo-so');
const buf=t=>Buffer.from(t,'utf8');
const points=buf(SO+'\n0,,,401,libmath.so,sqrt,sample\n250,,,401,libtest.so,sqrt,sample\n260,,,401,libtest.so,sqrt,sample\n');
const badRow=(line)=>()=>decode(buf(SO+'\n'+line));
test('Android 15 实测 CSV：字节、包数和覆盖时间',()=>{
  const s=overview(net);
  assert.equal(s.activities,6);
  assert.equal(s.intervals,4);
  assert.equal(s.totals.rx_bytes,297352);
  assert.equal(s.totals.tx_bytes,10352);
  assert.equal(s.totals.rx_packets,223);
  assert.equal(s.totals.tx_packets,188);
  assert.equal(s.observed_ms,64620);
  assert.equal(s.unobserved_ms,8491);
  assert.equal(s.last_interval_ms,64638);
});
test('流量时间筛选、零流量、分页和峰值',()=>{
  const events=timeline(net,{kind:'activity',limit:2});
  assert.equal(events.matches,6);assert.equal(events.next_offset,2);
  assert.equal(timeline(net,{kind:'traffic',include_idle:false}).matches,3);
  assert.equal(timeline(net,{from_ms:16178,to_ms:16178}).items[0].kind,'traffic');
  assert.equal(peaks(net,{direction:'rx'}).items[0].end_ms,48484);
  assert.equal(compare(net,net).rx_Bps_delta,0);
});
test('未采到流量时不填零，不从流量推导 SO 活动',()=>{
  const entry=['app','4','session','已停止监控',...Array(15).fill('')];
  const s=overview(decode(buf(NET+'\n'+entry.join(','))));
  assert.equal(s.totals.rx_bytes,null);assert.equal(s.rx_Bps,null);
  assert.throws(()=>hotspots(net),/不包含原生调用/);
  assert.throws(()=>timeline(native),/流量/);
});
test('原生实测自检：两个线程，19 次调用，一次入参检查失败',()=>{
  const s=overview(native);
  assert.equal(s.calls,19);assert.equal(s.threads,2);assert.equal(s.errors,1);
  const top=hotspots(native,{sort:'count'}).items[0];
  assert.equal(top.symbol,'checksum');assert.equal(top.calls,13);
  assert.ok(top.max_us>=top.p95_us && top.cpu_us>=0);
  assert.equal(nativeEvents(native,{errors_only:true})[0].symbol,'checksum');
  assert.equal(hotspots(native,{group_by:'thread'}).items.length,2);
  assert.ok(native.rows.every((r,i)=>!i||r.start_us>=native.rows[i-1].start_us));
});
test('采样仅按命中数统计，同名函数按库区分',()=>{
  const data=decode(points),s=overview(data);
  assert.equal(s.samples,3);assert.equal(s.calls,undefined);
  const h=hotspots(data);
  assert.equal(h.group_count,2);assert.equal(h.items[0].samples,2);
  assert.equal(h.items[0].wall_us,undefined);
  assert.equal(nativeEvents(data,{tid:401,library:'libtest.so',from_us:251}).length,1);
  assert.throws(()=>hotspots(data,{sort:'wall_us'}),/采样/);
});
test('拒绝无效字段、混合样本与异常时长',()=>{
  assert.throws(badRow('0,1,2,5,lib.so,x,sample'));
  assert.throws(badRow('0,-1,2,5,lib.so,x,ok'));
  assert.throws(badRow('0,1,2,5,lib.so,=formula,error'));
  assert.throws(badRow('0,1,2,5,lib.so,x,error\n0,,,5,lib.so,x,sample'));
  assert.throws(()=>decode(buf('a,b,c\n1,2,3')));
});
test('导入去重、文件名限制与符号链接隔离',async t=>{
  const root=await mkdtemp(path.join(os.tmpdir(),'pulse-unit-'));
  t.after(()=>rm(root,{recursive:true,force:true}));
  const local=new Sessions(root,'');
  assert.equal((await local.save(points,'so')).duplicate,false);
  assert.equal((await local.save(points,'so')).duplicate,true);
  assert.equal((await local.list()).files.length,1);
  await assert.rejects(local.read('../a.csv'));
  await symlink(path.join(root,(await local.list()).files[0]),path.join(root,'alias.csv'));
  await assert.rejects(local.read('alias.csv'));
  await assert.rejects(local.save(points,'network'));
  await assert.rejects(local.importUsb({type:'so'}));
});
test('USB 固定导出名：用本地测试程序核对传参、解析与去重',async t=>{
  const root=await mkdtemp(path.join(os.tmpdir(),'pulse-adb-'));
  t.after(()=>rm(root,{recursive:true,force:true}));
  const executable=path.join(root,'test-adapter');
  await writeFile(executable,'#!/bin/sh\n[ "$#" = 3 ] && [ "$1" = "-d" ] && [ "$2" = "exec-out" ] && [ "$3" = "cat \'/sdcard/Download/PulseTrace-SO (2).csv\'" ] || exit 1\ncat <<\'SAMPLE\'\n'+points.toString()+'SAMPLE\n',{mode:0o700});
  const adapter=new Sessions(root,executable);
  assert.equal((await adapter.importUsb({type:'so',copy:2})).records,3);
  await assert.rejects(adapter.importUsb({type:'so',copy:-1}));
  await assert.rejects(adapter.importUsb({type:'so',copy:'not-a-number'}));
});
