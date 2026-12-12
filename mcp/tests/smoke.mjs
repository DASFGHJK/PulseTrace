import {Client} from '@modelcontextprotocol/sdk/client/index.js';
import {StdioClientTransport} from '@modelcontextprotocol/sdk/client/stdio.js';
import assert from 'node:assert/strict';
import {mkdtemp,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {fileURLToPath} from 'node:url';

const data=await mkdtemp(path.join(tmpdir(),'pulsetrace-smoke-'));
const transport=new StdioClientTransport({
  command:process.execPath,args:[fileURLToPath(new URL('../src/server.mjs',import.meta.url))],
  env:{PULSETRACE_DIR:data,PULSETRACE_ADB:''}
});
const client=new Client({name:'pulsetrace-integration',version:'1.2.0'});
async function run(name,args={}){
  const result=await client.callTool({name:'pulsetrace_'+name,arguments:args});
  assert.ok(!result.isError,JSON.stringify(result.content));
  assert.deepEqual(result.structuredContent,JSON.parse(result.content[0].text));
  return result.structuredContent;
}
try{
  await client.connect(transport);
  const tools=await client.listTools();
  assert.equal(tools.tools.length,11);
  assert.equal((await run('list')).usb_enabled,false);
  const session='demo-network';
  const s=await run('summary',{session});assert.equal(s.totals.rx_bytes,297352);
  assert.equal((await run('timeline',{session,kind:'activity'})).matches,6);
  assert.equal((await run('peaks',{session,limit:1})).items.length,1);
  assert.equal((await run('compare',{baseline:session,current:session})).tx_bytes_delta,0);
  const hot=await run('so_hotspots',{session:'demo-so',sort:'count'});
  assert.equal(hot.items[0].calls,13);
  const err=await run('so_events',{session:'demo-so',errors_only:true});assert.equal(err.matches,1);
  const d={session:'demo-debug'};
  assert.equal((await run('summary',d)).events,10);
  assert.equal((await run('debug_events',{...d,kind:'http',errors_only:true})).items[0].code,503);
  assert.deepEqual((await run('debug_chain',{...d,id:5})).path,[1,3,4,5]);
  assert.equal((await run('http_summary',d)).matches,2);
  assert.equal((await run('so_hotspots',{...d,sort:'count'})).matched_events,7);
  const k={session:'demo-kernel'};
  const probe=await run('kernel_events',{...k,symbol:'pageAndWait',sort:'minor_faults'});
  assert.equal(probe.matches,1);assert.equal(probe.items[0].minor_faults,65);
  assert.equal((await run('summary',k)).kernel_records,8);
  const bad=await client.callTool({name:'pulsetrace_summary',arguments:{session:'../hidden.csv'}});
  assert.ok(bad.isError);
  console.log('PASS MCP stdio: 11 tools, thread counters, network, SO, linked HTTP/native events, invalid path rejection.');
}finally{await client.close();await rm(data,{recursive:true,force:true});}
