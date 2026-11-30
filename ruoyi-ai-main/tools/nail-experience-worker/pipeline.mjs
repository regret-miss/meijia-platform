import { NodeIO } from '@gltf-transform/core';
import { ALL_EXTENSIONS } from '@gltf-transform/extensions';
import { dedup, prune, meshopt, simplify, textureCompress, weld } from '@gltf-transform/functions';
import { MeshoptEncoder, MeshoptDecoder, MeshoptSimplifier } from 'meshoptimizer';
import sharp from 'sharp';
import { createHash } from 'node:crypto';
import { readFile, writeFile, mkdir, stat } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { nailDocument } from './geometry.mjs';
import { prepareImage, materialTextures } from './materials.mjs';
import { extractSourceRegion } from './source-region.mjs';

await Promise.all([MeshoptEncoder.ready,MeshoptDecoder.ready,MeshoptSimplifier.ready]);
export const io=new NodeIO().registerExtensions(ALL_EXTENSIONS).registerDependencies({'meshopt.encoder':MeshoptEncoder,'meshopt.decoder':MeshoptDecoder});

export function assertEmbeddedGlb(bytes) {
  if(bytes.length<20 || bytes.length>15728640 || bytes.readUInt32LE(0)!==0x46546c67 || bytes.readUInt32LE(4)!==2 || bytes.readUInt32LE(8)!==bytes.length) throw new Error('INVALID_GLB');
  const length=bytes.readUInt32LE(12);
  if(length+20>bytes.length || bytes.readUInt32LE(16)!==0x4e4f534a) throw new Error('INVALID_GLB');
  const json=JSON.parse(bytes.subarray(20,20+length).toString('utf8'));
  if([...(json.buffers||[]),...(json.images||[])].some(item=>item.uri)) throw new Error('EXTERNAL_GLB_RESOURCE');
}

export function validateDocument(doc) {
  const scene=doc.getRoot().getDefaultScene()||doc.getRoot().listScenes()[0];
  if(!scene) throw new Error('EMPTY_SCENE');
  let faces=0;
  scene.traverse(node=>{for(const p of node.getMesh()?.listPrimitives()||[]) {
    if(p.getMode()!==4) throw new Error('NON_TRIANGLE_GEOMETRY');
    const a=p.getAttribute('POSITION');
    if(!a || !a.getArray()?.every(Number.isFinite)) throw new Error('INVALID_VERTICES');
    const idx=p.getIndices();
    if(idx && !idx.getArray().every(i=>Number.isInteger(i)&&i>=0&&i<a.getCount())) throw new Error('INVALID_INDICES');
    faces+=(idx?.getCount()||a.getCount())/3;
  }});
  if(!faces || faces>250000 || !Number.isInteger(faces)) throw new Error('INVALID_FACE_COUNT');
  for(const texture of doc.getRoot().listTextures()) if(!texture.getImage()?.length) throw new Error('MISSING_TEXTURE');
  return faces;
}

export async function build({input,output,baseModel='ALMOND_MEDIUM',material='GLOSS',kind='QUICK_TEXTURED',ktx2=false,sourceRegion}) {
  await mkdir(output,{recursive:true});
  const bytes=await readFile(input);
  if(bytes.length>(kind==='TRIPO_HERO'?15728640:10485760)) throw new Error('SOURCE_TOO_LARGE');
  let prepared;
  if(kind==='TRIPO_HERO') {
    if(sourceRegion!==undefined)throw new Error('INVALID_SOURCE_REGION');
    assertEmbeddedGlb(bytes);
  } else prepared=await prepareImage(sourceRegion===undefined?bytes:await extractSourceRegion(bytes,sourceRegion));
  const result={schemaVersion:'1.0',kind,baseModel,files:{}};
  for(const tier of ['standard','lite']) {
    const size=tier==='standard'?2048:1024;
    const doc=kind==='TRIPO_HERO'?await io.readBinary(bytes):nailDocument(baseModel,tier==='standard'?48:24);
    let faces=validateDocument(doc);
    if(prepared) {
      const maps=await materialTextures(prepared.crop,size,material,kind==='RELIEF_ENHANCED');
      const surface=doc.getRoot().listMaterials().find(m=>m.getName()==='NailSurface');
      const tex=(name,data)=>doc.createTexture(name).setImage(data).setMimeType('image/png');
      surface.setBaseColorFactor([1,1,1,1]).setBaseColorTexture(tex('BaseColor',maps.base)).setRoughnessFactor(maps.params.roughness).setMetallicFactor(maps.params.metallic);
      if(maps.normal) {
        surface.setNormalTexture(tex('Normal',maps.normal)).setNormalScale(.4)
          .setMetallicRoughnessTexture(tex('RoughnessMetallic',maps.roughness)).setMetallicFactor(1).setRoughnessFactor(1);
        if(tier==='standard') await writeFile(path.join(output,'height.png'),maps.height);
      }
    }
    const limit=tier==='standard'?20000:5000;
    if(faces>limit) await doc.transform(weld(),simplify({simplifier:MeshoptSimplifier,ratio:limit/faces,error:.002,lockBorder:true}));
    await doc.transform(dedup(),prune({keepLeaves:true}),textureCompress({encoder:sharp,targetFormat:'png',resize:[size,size]}));
    faces=validateDocument(doc);
    if(faces>limit) throw new Error('FACE_BUDGET_EXCEEDED');
    await doc.transform(meshopt({encoder:MeshoptEncoder,level:'medium'}));
    const target=path.join(output,`${tier}.glb`);
    await io.write(target,doc);
    if(ktx2) {
      const cli=fileURLToPath(new URL('./node_modules/@gltf-transform/cli/bin/cli.js',import.meta.url));
      const compressed=path.join(output,`${tier}-ktx.glb`);
      const run=spawnSync(process.execPath,[cli,'etc1s',target,compressed,'--quality','180'],{timeout:90000,windowsHide:true,stdio:'pipe'});
      if(run.status!==0) throw new Error('KTX2_TOOL_FAILED');
      await writeFile(target,await readFile(compressed));
    }
    const final=await readFile(target); assertEmbeddedGlb(final);
    if(final.length>(tier==='standard'?8388608:3145728)) throw new Error('ASSET_BYTE_BUDGET_EXCEEDED');
    // Decode the exact output to catch broken compression, not just input topology.
    validateDocument(await io.readBinary(final));
    result.files[tier]={file:`${tier}.glb`,bytes:final.length,sha256:createHash('sha256').update(final).digest('hex'),faceCount:faces,geometryCompression:'meshopt',textureCompression:ktx2?'ktx2':'png'};
  }
  if(prepared) {await writeFile(path.join(output,'poster.webp'),prepared.poster);result.poster='poster.webp';}
  await writeFile(path.join(output,'manifest.json'),JSON.stringify(result));
  return result;
}

if(process.argv[1]===fileURLToPath(import.meta.url)) {
  try {
    const request=JSON.parse(await readFile(process.argv[2],'utf8'));
    await build(request);
  } catch(error) { console.error(/^[A-Z_]+$/.test(error.message)?error.message:'WORKER_PROCESSING_FAILED');process.exitCode=1; }
}
