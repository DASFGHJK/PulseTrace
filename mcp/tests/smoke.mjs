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
const client=new Client({name:'pulsetrace-integration',version:'1.1.0'});
async function run(name,args={}){
  const result=await client.callTool({name:'pulsetrace_'+name,arguments:args});
  assert.ok(!result.isError,JSON.stringify(result.content));
  assert.deepEqual(result.structuredContent,JSON.parse(result.content[0].text));
  return result.structuredContent;
}
try{
  await client.connect(transport);
  const tools=await client.listTools();
  assert.equal(tools.tools.length,7);
  assert.equal((await run('list')).usb_enabled,false);
  const session='demo-network';
  const s=await run('summary',{session});assert.equal(s.totals.rx_bytes,297352);
  assert.equal((await run('timeline',{session,kind:'activity'})).matches,6);
  assert.equal((await run('peaks',{session,limit:1})).items.length,1);
  assert.equal((await run('compare',{baseline:session,current:session})).tx_bytes_delta,0);
  const hot=await run('so_hotspots',{session:'demo-so',sort:'count'});
  assert.equal(hot.items[0].calls,13);
  const err=await run('so_events',{session:'demo-so',errors_only:true});assert.equal(err.matches,1);
  const bad=await client.callTool({name:'pulsetrace_summary',arguments:{session:'../hidden.csv'}});
  assert.ok(bad.isError);
  console.log('PASS MCP stdio: 7 tools, 297352 RX bytes, 19 native calls, 1 validation error.');
}finally{await client.close();await rm(data,{recursive:true,force:true});}
