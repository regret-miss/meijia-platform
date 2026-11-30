import sharp from 'sharp';
import {mkdir,writeFile} from 'node:fs/promises';
import path from 'node:path';

const out=path.resolve(process.argv[2]||'../../../../engie-main/public/nail-designs');await mkdir(out,{recursive:true});
const palettes=[['lotus','#d799a6','#f1dbcf','#b88c48'],['indigo','#486583','#d8e3e0','#a9bec5'],['brocade','#a15352','#e1b97a','#7d3238'],['orchid','#b19abc','#e4d9e6','#9b7caa'],['jade','#7b9d8b','#d5ded0','#b4985a'],['moon','#e3e3de','#9cb4ba','#fbf7f0'],['cinnabar','#933c48','#dab876','#541c2c'],['peach','#e7b5b8','#f0dcd3','#b7846e']];
for(const [id,base,light,gold] of palettes){
  let art='';
  if(['lotus','orchid','peach'].includes(id)) {
    for(let k=0;k<5;k++) {const x=80+(k%2)*140,y=100+k*155;
      art+=`<path d="M ${x} ${y+50} Q ${x+170} ${y+80} 180 ${y+230}" fill="none" stroke="${gold}" stroke-width="2"/>`;
      for(let i=0;i<7;i++)art+=`<ellipse cx="${x}" cy="${y-26}" rx="15" ry="38" transform="rotate(${i*360/7} ${x} ${y})" fill="${light}" fill-opacity=".8" stroke="${gold}" stroke-opacity=".55" stroke-width=".8"/>`;
      art+=`<circle cx="${x}" cy="${y}" r="7" fill="${gold}"/>`;
    }
  }else if(id==='brocade') {
    for(let y=-100;y<1100;y+=180)for(let x=-60;x<480;x+=160)art+=`<path d="M ${x} ${y} l 75 85 -75 85 -75 -85 Z m 0 28 l 50 57 -50 57 -50 -57 Z" fill="none" stroke="${light}" stroke-width="4"/><path d="M ${x} ${y+45} l 36 40 -36 40 -36 -40 Z" fill="${gold}" fill-opacity=".6"/>`;
  }else {
    for(let i=0;i<18;i++)art+=`<path d="M -70 ${i*63} C 70 ${i*63-120},160 ${i*63+140},480 ${i*63-80}" fill="none" stroke="${i%3===0?gold:light}" stroke-width="${i%3===0?2:14}" stroke-opacity="${i%3===0?.9:.3}"/>`;
    if(['cinnabar','jade'].includes(id))for(let i=0;i<38;i++)art+=`<path d="M ${(i*71)%370} ${(i*113)%980} l 12 -6 8 19 -16 4 Z" fill="${gold}" opacity=".7"/>`;
  }
  const texture=`<svg xmlns="http://www.w3.org/2000/svg" width="400" height="1000"><rect width="400" height="1000" fill="${base}"/>${art}</svg>`;
  const tex=await sharp(Buffer.from(texture)).png().toBuffer();await writeFile(path.join(out,`${id}-texture.png`),tex);
  const data=`data:image/png;base64,${tex.toString('base64')}`;
  const nail='M 0 -145 C 43 -145 61 -86 61 -24 L 61 100 Q 61 143 0 143 Q -61 143 -61 100 L -61 -24 C -61 -86 -43 -145 0 -145 Z';
  let nails='';
  for(let i=0;i<5;i++) {
    const x=106+i*122,y=235+Math.abs(i-2)*22,angle=(i-2)*7,scale=i===2?1.04:i===0||i===4?.72:.88;
    nails+=`<g transform="translate(${x} ${y}) rotate(${angle}) scale(${scale})"><path d="${nail}" fill="#734951" opacity=".12" filter="url(#shadow)" transform="translate(4 15)"/><g clip-path="url(#nail)"><image href="${data}" x="-63" y="-147" width="126" height="294" preserveAspectRatio="none"/><rect x="-63" y="-147" width="126" height="294" fill="url(#shine)"/><path d="M -31 -92 Q -42 -48 -39 71" fill="none" stroke="white" stroke-opacity=".45" stroke-width="5" stroke-linecap="round"/></g><path d="${nail}" fill="none" stroke="${gold}" stroke-opacity=".28" stroke-width="1"/></g>`;
  }
  const svg=`<svg xmlns="http://www.w3.org/2000/svg" width="700" height="470"><defs><clipPath id="nail"><path d="${nail}"/></clipPath><filter id="shadow" x="-60%" y="-30%" width="220%" height="200%"><feGaussianBlur stdDeviation="10"/></filter><linearGradient id="shine"><stop offset="0" stop-color="#3c1d2b" stop-opacity=".25"/><stop offset=".25" stop-color="white" stop-opacity=".35"/><stop offset=".5" stop-color="white" stop-opacity="0"/><stop offset="1" stop-color="#351a20" stop-opacity=".22"/></linearGradient></defs><rect width="700" height="470" fill="${light}" fill-opacity=".28"/><rect width="700" height="470" fill="#faf6f2" fill-opacity=".6"/>${nails}</svg>`;
  await sharp(Buffer.from(svg)).webp({quality:94}).toFile(path.join(out,`${id}-poster.webp`));
}
console.log('Eight labelled sample designs rendered.');
