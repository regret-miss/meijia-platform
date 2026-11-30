import { mkdir, writeFile } from 'node:fs/promises';
import path from 'node:path';
import sharp from 'sharp';
import { nailDocument, MODELS } from './geometry.mjs';
import { io } from './pipeline.mjs';

const target=path.resolve(process.argv[2]||'../../../../engie-main/public/nail-models');
for(const modelId of MODELS) {
  const dir=path.join(target,modelId);await mkdir(dir,{recursive:true});
  await io.write(path.join(dir,'base.glb'),nailDocument(modelId,48));
  await io.write(path.join(dir,'lite.glb'),nailDocument(modelId,24));
  const svg='<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024"><rect width="1024" height="1024" fill="#faf7f3"/><rect x="20" y="20" width="860" height="984" fill="#a24663"/><rect x="960" y="20" width="40" height="984" fill="#b58486"/></svg>';
  await sharp(Buffer.from(svg)).png().toFile(path.join(dir,'uv-guide.png'));
  await writeFile(path.join(dir,'metadata.json'),JSON.stringify({modelId,version:'1.0.0',assetType:'FIXED_FALLBACK',frontAxis:'+Z',upAxis:'+Y',standardGlb:'base.glb',liteGlb:'lite.glb',uvGuide:'uv-guide.png',disclaimer:'仅用于视觉体验，不代表实物尺寸或生产结构'}));
}
console.log(`Built ${MODELS.length} templates in ${target}`);
