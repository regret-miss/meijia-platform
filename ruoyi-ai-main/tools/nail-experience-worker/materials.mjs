import sharp from 'sharp';

export const PROFILES = {
  GLOSS: {roughness:.32, metallic:0}, MATTE:{roughness:.68,metallic:0},
  GOLD:{roughness:.24,metallic:.8}, GLITTER:{roughness:.28,metallic:.4}, RELIEF:{roughness:.36,metallic:.05},
};

// 只移除连通到图像外边界的背景，封闭在甲面内部的白色纹样不是背景。
function exteriorMask(data,w,h,bg,hasAlpha) {
  const mask=new Uint8Array(w*h),queue=new Int32Array(w*h);
  let count=0;
  const visit=i=>{
    if(mask[i])return;
    const at=i*4;
    const background=hasAlpha?data[at+3]<255:Math.hypot(data[at]-bg[0],data[at+1]-bg[1],data[at+2]-bg[2])<35;
    if(background){mask[i]=1;queue[count++]=i;}
  };
  for(let x=0;x<w;x++){visit(x);visit((h-1)*w+x);}
  for(let y=0;y<h;y++){visit(y*w);visit(y*w+w-1);}
  for(let cursor=0;cursor<count;cursor++) {
    const i=queue[cursor],x=i%w;
    if(x>0)visit(i-1);if(x<w-1)visit(i+1);
    if(i>=w)visit(i-w);if(i<(h-1)*w)visit(i+w);
  }
  return mask;
}

function extendExterior(data,w,h,outside) {
  // 向内避开两像素抗锯齿混色带，防止把白底混合色大面积扩散出去。
  for(let pass=0;pass<2;pass++) {
    const previous=outside.slice();
    for(let i=0;i<outside.length;i++) if(!previous[i]) {
      const x=i%w;
      if((x>0&&previous[i-1])||(x<w-1&&previous[i+1])||(i>=w&&previous[i-w])||(i<(h-1)*w&&previous[i+w]))outside[i]=1;
    }
  }
  const queue=new Int32Array(w*h);
  let count=0;
  for(let i=0;i<outside.length;i++) if(!outside[i]) {
    // 透明孔洞/半透明甲面不作实色猜测，应人工确认输入。
    if(data[i*4+3]<255)throw new Error('SOURCE_REQUIRES_REVIEW');
    queue[count++]=i;
  }
  if(!count)throw new Error('SOURCE_REQUIRES_REVIEW');
  const fill=(next,source)=>{
    if(!outside[next])return;
    data.copy(data,next*4,source*4,source*4+4);
    outside[next]=0;queue[count++]=next;
  };
  // 多源广度优先延展，核心像素原样保留；只填背景及上述混色边缘，不把纹样重新拉伸。
  for(let cursor=0;cursor<count;cursor++) {
    const i=queue[cursor],x=i%w;
    if(x>0)fill(i-1,i);if(x<w-1)fill(i+1,i);
    if(i>=w)fill(i-w,i);if(i<(h-1)*w)fill(i+w,i);
  }
}

// Conservative foreground extraction: ambiguous multi-object photographs must be reviewed,
// never silently passed to an AI-like segmentation algorithm that does not exist.
export async function prepareImage(bytes) {
  const image=sharp(bytes,{limitInputPixels:16777216,failOn:'warning'});
  const meta=await image.metadata();
  if(!['png','jpeg','webp'].includes(meta.format) || meta.pages>1 || meta.width<256 || meta.height<256) throw new Error('INVALID_SOURCE_IMAGE');
  const {data,info}=await image.rotate().resize(256,256,{fit:'inside'}).ensureAlpha().raw().toBuffer({resolveWithObject:true});
  const w=info.width,h=info.height, total=w*h;
  const bg=[0,1,2].map(c=>[0,w-1,(h-1)*w,total-1].reduce((sum,i)=>sum+data[i*4+c],0)/4);
  const hasAlpha=[...data].some((v,i)=>i%4===3 && v<128);
  if(!hasAlpha && [0,w-1,(h-1)*w,total-1].some(i=>Math.hypot(...bg.map((v,c)=>data[i*4+c]-v))>20))throw new Error('SOURCE_REQUIRES_REVIEW');
  const exterior=exteriorMask(data,w,h,bg,hasAlpha);
  const mask=new Uint8Array(total);
  for(let i=0;i<total;i++) mask[i]=1-exterior[i];
  const seen=new Uint8Array(total), components=[];
  for(let start=0;start<total;start++) {
    if(!mask[start]||seen[start]) continue;
    const queue=[start]; seen[start]=1;
    let left=w,right=0,top=h,bottom=0;
    for(let cursor=0;cursor<queue.length;cursor++) {
      const at=queue[cursor], x=at%w,y=Math.floor(at/w);
      left=Math.min(left,x); right=Math.max(right,x); top=Math.min(top,y); bottom=Math.max(bottom,y);
      for(const [nx,ny] of [[x-1,y],[x+1,y],[x,y-1],[x,y+1]]) {
        const next=ny*w+nx;
        if(nx>=0&&nx<w&&ny>=0&&ny<h&&mask[next]&&!seen[next]) {seen[next]=1;queue.push(next);}
      }
    }
    components.push({count:queue.length,left,right,top,bottom});
  }
  components.sort((a,b)=>b.count-a.count);
  const main=components[0];
  if(!main || main.count<total*.2 || main.count>total*.95 || components.slice(1).some(c=>c.count>main.count*.15)) throw new Error('SOURCE_REQUIRES_REVIEW');
  const normalized=await sharp(bytes,{limitInputPixels:16777216}).rotate().png().toBuffer();
  const dims=await sharp(normalized).metadata();
  const left=Math.floor(main.left/w*dims.width),top=Math.floor(main.top/h*dims.height);
  const {data:cropped,info:cropInfo}=await sharp(normalized).extract({left,top,width:Math.min(dims.width-left,Math.ceil((main.right-main.left+1)/w*dims.width)),height:Math.min(dims.height-top,Math.ceil((main.bottom-main.top+1)/h*dims.height))}).ensureAlpha().raw().toBuffer({resolveWithObject:true});
  extendExterior(cropped,cropInfo.width,cropInfo.height,exteriorMask(cropped,cropInfo.width,cropInfo.height,bg,hasAlpha));
  const crop=await sharp(cropped,{raw:{width:cropInfo.width,height:cropInfo.height,channels:4}}).png().toBuffer();
  return {crop,poster:await sharp(normalized).resize(1200,1200,{fit:'inside',withoutEnlargement:true}).webp({quality:88}).toBuffer()};
}

export async function materialTextures(crop,size,profile,relief) {
  const params=PROFILES[profile]; if(!params) throw new Error('UNKNOWN_MATERIAL');
  // Match the front UV island. A two-pixel bleed avoids white seams under minification.
  const front=await sharp(crop).flatten({background:'#d8aaa9'}).resize(Math.round(size*.9),size,{fit:'fill'}).png().toBuffer();
  const base=await sharp({create:{width:size,height:size,channels:3,background:'#b58486'}}).composite([{input:front,left:0,top:0}]).png().toBuffer();
  if(!relief) return {base,params};
  const gray=await sharp(base).greyscale().blur(1.2).normalise().raw().toBuffer();
  const normal=Buffer.alloc(size*size*3),rough=Buffer.alloc(size*size*3),height=Buffer.alloc(size*size);
  for(let y=0;y<size;y++) for(let x=0;x<size;x++) {
    const i=y*size+x, sample=(dx,dy)=>gray[Math.max(0,Math.min(size-1,y+dy))*size+Math.max(0,Math.min(size-1,x+dx))]/255;
    const dx=(sample(1,0)-sample(-1,0))*.65,dy=(sample(0,1)-sample(0,-1))*.65;
    const z=1/Math.hypot(dx,dy,1);
    normal[i*3]=Math.round((-.5*dx*z+.5)*255); normal[i*3+1]=Math.round((.5*dy*z+.5)*255); normal[i*3+2]=Math.round((.5*z+.5)*255);
    rough[i*3]=255; rough[i*3+1]=Math.round(Math.min(.9,Math.max(.08,params.roughness+(sample(0,0)-.5)*.12))*255);
    rough[i*3+2]=Math.round(params.metallic*255);height[i]=Math.round(gray[i]*.2);
  }
  const png=(data,channels)=>sharp(data,{raw:{width:size,height:size,channels}}).png().toBuffer();
  return {base,params,normal:await png(normal,3),roughness:await png(rough,3),height:await png(height,1)};
}
