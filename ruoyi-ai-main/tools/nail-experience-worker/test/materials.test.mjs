import test from 'node:test';
import assert from 'node:assert/strict';
import sharp from 'sharp';
import {prepareImage,materialTextures} from '../materials.mjs';

async function sample(transparent=false,fill='#ad556e') {
  return sharp(Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="512" height="768">${transparent?'':'<rect width="512" height="768" fill="white"/>'}<rect x="96" y="100" width="320" height="568" rx="140" fill="${fill}"/><circle cx="240" cy="300" r="36" fill="white"/><circle cx="310" cy="540" r="24" fill="#274d65"/></svg>`)).png().toBuffer();
}

for(const transparent of [false,true]) test(`${transparent?'透明':'白'}底：角部延展甲面颜色，内部白纹样和方向保留`,async()=>{
  const input=await sample(transparent),before=Buffer.from(input);
  const {crop,poster}=await prepareImage(input);
  const {data,info}=await sharp(crop).ensureAlpha().raw().toBuffer({resolveWithObject:true});
  const at=(x,y)=>Array.from(data.subarray((y*info.width+x)*4,(y*info.width+x)*4+4));
  for(const [x,y] of [[0,0],[info.width-1,0],[0,info.height-1],[info.width-1,info.height-1]]) {
    const color=at(x,y);
    assert.equal(color[3],255);
    assert.ok(color[0]>color[1]*1.3 && color[0]<230,`角部不能仍是背景：${color}`);
  }
  assert.deepEqual(at(Math.round(info.width*.45),Math.round(info.height*.352)),[255,255,255,255]);
  const blue=at(Math.round(info.width*.67),Math.round(info.height*.775));
  assert.ok(blue[2]>blue[0] && blue[1]>blue[0]);
  assert.deepEqual(input,before,'原图不改写');
  assert.ok(poster.length>0);
  for(const size of [1024,2048]) {
    const maps=await materialTextures(crop,size,'GLOSS',false);
    const {data:tex,info:shape}=await sharp(maps.base).raw().toBuffer({resolveWithObject:true});
    const i=(Math.round(size*.025)*shape.width+Math.round(size*.025))*shape.channels;
    assert.ok(tex[i]>tex[i+1]*1.3 && tex[i]<230,'UV 岛角部没有背景污染');
  }
});

test('白甲白底缺少可辨轮廓时要求人工处理',async()=>{
  await assert.rejects(prepareImage(await sample(false,'white')),/SOURCE_REQUIRES_REVIEW/);
});
