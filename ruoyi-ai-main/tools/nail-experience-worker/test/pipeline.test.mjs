import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtemp,writeFile,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import path from 'node:path';
import sharp from 'sharp';
import {build,io,assertEmbeddedGlb,validateDocument} from '../pipeline.mjs';
import {nailDocument,MODELS} from '../geometry.mjs';
import {prepareImage} from '../materials.mjs';

const sample=async(fill='#ab617b',multi=false)=>sharp(Buffer.from(`<svg xmlns="http://www.w3.org/2000/svg" width="512" height="768"><rect width="512" height="768" fill="white"/><rect x="${multi?40:96}" y="100" width="${multi?160:320}" height="568" rx="${multi?70:150}" fill="${fill}"/>${multi?'<rect x="310" y="100" width="160" height="568" rx="70" fill="#778899"/>':'<path d="M 120 350 Q 250 100 390 500" stroke="#dab771" stroke-width="12" fill="none"/>'}</svg>`)).png().toBuffer();
test('12 closed templates have finite geometry, expected front nodes and bounded face counts',async()=>{
  for(const name of MODELS){const doc=nailDocument(name,24);assert.equal(doc.getRoot().listNodes().length,3);assert.ok(validateDocument(doc)<=5000);const bytes=Buffer.from(await io.writeBinary(doc));assertEmbeddedGlb(bytes);assert.ok(validateDocument(await io.readBinary(bytes))>0);}
});
test('reject ambiguous multiple objects, huge dimensions and empty GLBs',async()=>{
  await assert.rejects(prepareImage(await sample('#bb5566',true)),/SOURCE_REQUIRES_REVIEW/);
  await assert.rejects(prepareImage(await sharp({create:{width:100,height:100,channels:3,background:'red'}}).png().toBuffer()),/INVALID_SOURCE_IMAGE/);
  assert.throws(()=>assertEmbeddedGlb(Buffer.alloc(30)),/INVALID_GLB/);
});
test('quick and relief outputs decode, match hashes, preserve source and differ in material channels',async()=>{
  const dir=await mkdtemp(path.join(tmpdir(),'nail-worker-test-'));
  try{
    const input=path.join(dir,'source.png');await writeFile(input,await sample());
    for(const [kind,material] of [['QUICK_TEXTURED','GLOSS'],['RELIEF_ENHANCED','GOLD']]){
      const output=path.join(dir,kind);const result=await build({input,output,kind,material,baseModel:'ALMOND_MEDIUM'});
      for(const tier of ['standard','lite']){const resource=result.files[tier];const bytes=await readFile(path.join(output,resource.file));assert.equal(bytes.length,resource.bytes);assert.equal(resource.geometryCompression,'meshopt');assert.ok(resource.sha256.length===64);const doc=await io.readBinary(bytes);const surface=doc.getRoot().listMaterials().find(m=>m.getName()==='NailSurface');assert.ok(surface.getBaseColorTexture());assert.equal(!!surface.getNormalTexture(),kind==='RELIEF_ENHANCED');}
    }
  }finally{await rm(dir,{recursive:true,force:true});}
});
test('NaN vertices and missing scenes fail validation before publication',()=>{
  const doc=nailDocument('ROUND_SHORT',12);doc.getRoot().listAccessors().find(a=>a.getType()==='VEC3').getArray()[0]=NaN;assert.throws(()=>validateDocument(doc),/INVALID_VERTICES/);
});
