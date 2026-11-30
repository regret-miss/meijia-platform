import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,writeFile,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import sharp from 'sharp';
import {extractSourceRegion,validateSourceRegion} from '../source-region.mjs';
import {prepareImage} from '../materials.mjs';
import {build,io,validateDocument} from '../pipeline.mjs';

const region={confirmed:true,points:[[.1,.15],[.4,.15],[.4,.85],[.1,.85]]};
const board=()=>sharp(Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="1000" height="800"><rect width="1000" height="800" fill="white"/><rect x="100" y="120" width="300" height="560" fill="#b24e68"/><rect x="600" y="120" width="300" height="560" fill="blue"/><circle cx="240" cy="300" r="30" fill="white"/></svg>')).png().toBuffer();

test('人工选区拒绝未确认、越界、非有限坐标、自交和退化轮廓',()=>{
  for(const bad of [null,{...region,confirmed:false},{...region,points:[[0,0],[1,0],[NaN,1]]},{...region,points:[[0,0],[2,0],[1,1]]},{...region,points:[[0,0],[1,1],[0,1],[1,0]]},{...region,points:[[0,0],[.5,.5],[1,1]]}])assert.throws(()=>validateSourceRegion(bad),/INVALID_SOURCE_REGION/);
  assert.deepEqual(validateSourceRegion(region),region.points);
});

test('只提取选中的一枚，保留白色纹样和源图；小选区不放大',async()=>{
  const source=await board(),before=Buffer.from(source);
  await assert.rejects(prepareImage(source),/SOURCE_REQUIRES_REVIEW/);
  const selected=await extractSourceRegion(source,region);
  const prepared=await prepareImage(selected);
  const {data,info}=await sharp(prepared.crop).ensureAlpha().raw().toBuffer({resolveWithObject:true});
  let white=0;
  for(let i=0;i<data.length;i+=4){assert.equal(data[i+3],255);assert.ok(data[i]>=data[i+2],'不能混入右侧蓝甲');if(data[i]===255&&data[i+1]===255)white++;}
  assert.ok(white>100);assert.ok(info.width>=256);assert.deepEqual(source,before);
  await assert.rejects(extractSourceRegion(source,{confirmed:true,points:[[0,0],[.1,0],[.1,.1]]}),/SOURCE_REGION_TOO_SMALL/);
});

test('非矩形轮廓遮掉外围，不把矩形内的背景全部保留',async()=>{
  const selected=await extractSourceRegion(await board(),{confirmed:true,points:[[.1,.15],[.4,.15],[.25,.85]]});
  const {data,info}=await sharp(selected).ensureAlpha().raw().toBuffer({resolveWithObject:true});
  const alpha=(x,y)=>data[(Math.floor(y*info.height)*info.width+Math.floor(x*info.width))*4+3];
  assert.equal(alpha(.2,.8),0);assert.equal(alpha(.5,.5),255);
});

test('选区接入真实生成管线，两档 GLB 可解码且原输入不变',async()=>{
  const dir=await mkdtemp(path.join(tmpdir(),'nail-region-test-'));
  try {
    const input=path.join(dir,'source.png'),source=await board();await writeFile(input,source);
    const result=await build({input,output:path.join(dir,'out'),sourceRegion:region,baseModel:'SQUARE_SHORT'});
    for(const tier of ['standard','lite'])assert.ok(validateDocument(await io.readBinary(await readFile(path.join(dir,'out',result.files[tier].file))))>0);
    assert.deepEqual(await readFile(input),source);
  } finally {await rm(dir,{recursive:true,force:true});}
});
