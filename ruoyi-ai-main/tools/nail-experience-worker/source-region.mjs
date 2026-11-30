import sharp from 'sharp';

const invalid=()=>{throw new Error('INVALID_SOURCE_REGION');};

// 坐标相对于 EXIF 校正后的整图。只接受人工确认的简单轮廓，不推断甲面。
export function validateSourceRegion(region) {
  if(!region || region.confirmed!==true || !Array.isArray(region.points) || region.points.length<3 || region.points.length>128)invalid();
  const points=region.points;
  for(const p of points)if(!Array.isArray(p)||p.length!==2||p.some(v=>typeof v!=='number'||!Number.isFinite(v)||v<0||v>1))invalid();
  const cross=(a,b,c)=>(b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0]);
  const on=(a,b,p)=>Math.abs(cross(a,b,p))<1e-12 && p[0]>=Math.min(a[0],b[0]) && p[0]<=Math.max(a[0],b[0]) && p[1]>=Math.min(a[1],b[1]) && p[1]<=Math.max(a[1],b[1]);
  let area=0;
  for(let i=0;i<points.length;i++) {
    const a=points[i],b=points[(i+1)%points.length];
    if(Math.hypot(a[0]-b[0],a[1]-b[1])<1e-8)invalid();
    area+=a[0]*b[1]-b[0]*a[1];
    for(let j=i+1;j<points.length;j++) {
      if(j===i+1 || (i===0&&j===points.length-1))continue;
      const c=points[j],d=points[(j+1)%points.length];
      if((cross(a,b,c)*cross(a,b,d)<0&&cross(c,d,a)*cross(c,d,b)<0)||on(a,b,c)||on(a,b,d)||on(c,d,a)||on(c,d,b))invalid();
    }
  }
  if(Math.abs(area)<1e-8)invalid();
  return points;
}

export async function extractSourceRegion(bytes,region) {
  const points=validateSourceRegion(region);
  const image=sharp(bytes,{limitInputPixels:16777216,failOn:'warning'});
  const meta=await image.metadata();
  if(!['png','jpeg','webp'].includes(meta.format)||meta.pages>1)throw new Error('INVALID_SOURCE_IMAGE');
  const {data,info}=await image.rotate().ensureAlpha().raw().toBuffer({resolveWithObject:true});
  const polygon=points.map(([x,y])=>[x*info.width,y*info.height]);
  const left=Math.floor(Math.min(...polygon.map(p=>p[0]))),top=Math.floor(Math.min(...polygon.map(p=>p[1])));
  const width=Math.ceil(Math.max(...polygon.map(p=>p[0])))-left,height=Math.ceil(Math.max(...polygon.map(p=>p[1])))-top;
  // 不把小选区放大冒充高清输入；沿用现有输入的 256 像素最低要求。
  if(width<256||height<256)throw new Error('SOURCE_REGION_TOO_SMALL');
  const margin=Math.ceil(Math.max(width,height)*.08),w=width+margin*2,h=height+margin*2;
  if(w*h>16777216)throw new Error('SOURCE_TOO_LARGE');
  const selected=Buffer.alloc(w*h*4);
  // 扫描线填充只复制轮廓内原像素，外围保持透明；原图不覆写。
  for(let y=top;y<top+height;y++) {
    const cuts=[],scan=y+.5;
    for(let i=0;i<polygon.length;i++) {
      const a=polygon[i],b=polygon[(i+1)%polygon.length];
      if((a[1]>scan)!==(b[1]>scan))cuts.push(a[0]+(scan-a[1])*(b[0]-a[0])/(b[1]-a[1]));
    }
    cuts.sort((a,b)=>a-b);
    for(let i=0;i+1<cuts.length;i+=2) {
      const start=Math.max(left,Math.ceil(cuts[i]-.5)),end=Math.min(left+width,Math.ceil(cuts[i+1]-.5));
      if(end>start)data.copy(selected,((y-top+margin)*w+start-left+margin)*4,(y*info.width+start)*4,(y*info.width+end)*4);
    }
  }
  return sharp(selected,{raw:{width:w,height:h,channels:4}}).png().toBuffer();
}
