import { Document } from '@gltf-transform/core';

export const MODELS = ['SQUARE_SHORT','SQUARE_MEDIUM','SQUARE_LONG','OVAL_SHORT','OVAL_MEDIUM','OVAL_LONG','ALMOND_SHORT','ALMOND_MEDIUM','ALMOND_LONG','COFFIN_MEDIUM','STILETTO_LONG','ROUND_SHORT'];

// A closed, curved shell. Front +Z, long axis +Y, centered in presentation units.
// The front UV is rectangular and deterministic; edge/back occupy separate islands.
export function nailDocument(modelId, segments = 48) {
  if (!MODELS.includes(modelId)) throw new Error('UNKNOWN_BASE_MODEL');
  const doc = new Document();
  const buffer = doc.createBuffer();
  const scene = doc.createScene('Nail');
  // §2.7：只同步已确认的短方圆、普通长方圆；其他兼容甲型保持原有输出。
  const squareProfile = modelId === 'SQUARE_SHORT'
    ? { length: 1.25, base: .88, tipDrop: .08, rootInset: .14, tipInset: .09, cornerStart: .6, arch: .16, curve: .04 }
    : modelId === 'SQUARE_LONG'
      ? { length: 1.7, base: .84, tipDrop: .12, rootInset: .11, tipInset: .04, cornerStart: .72, arch: .18, curve: .06 }
      : null;
  const length = squareProfile ? squareProfile.length : modelId.endsWith('LONG') ? 1.8 : modelId.endsWith('SHORT') ? 1.15 : 1.5;
  const width = squareProfile ? 1 : modelId.startsWith('ROUND') ? .84 : .72;
  const position = [], uv = [], indices = [];
  function halfWidth(t) {
    // 与 viewer 已确认的方圆参数同步，跨端采样回归防止再次漂移。
    if (squareProfile) return .5 * (t <= .42
      ? Math.sqrt(1 - (1 - squareProfile.base ** 2) * (1 - t / .42) ** 2)
      : 1 - squareProfile.tipDrop * ((t - .42) / .58) ** 6);
    const root = Math.sqrt(Math.max(.003, 1 - Math.pow((t - .5) / .53, 2)));
    if (modelId.startsWith('SQUARE')) return width * .5 * Math.min(1, .32 + 8 * Math.min(t, 1-t));
    if (modelId.startsWith('COFFIN')) return width * .5 * Math.min(.45 + t * 6, 1 - .45 * t);
    if (modelId.startsWith('STILETTO')) return width * .5 * Math.min(.25 + t * 4, 1.15 * (1-t) + .015);
    if (modelId.startsWith('ALMOND')) return width * .5 * root * (1 - .48 * t * t);
    return width * .5 * root;
  }
  for (let side=0; side<2; side++) {
    for (let j=0; j<=segments; j++) {
      const t = j / segments;
      for (let i=0; i<=segments; i++) {
        const s = i / segments, x = (2*s-1) * halfWidth(t);
        if (squareProfile) {
          const across = 2*s-1;
          const rootInset = squareProfile.rootInset * across ** 2;
          const tipInset = squareProfile.tipInset * Math.max(0, (Math.abs(across)-squareProfile.cornerStart)/(1-squareProfile.cornerStart)) ** 2;
          position.push(x, (t-.5)*length + rootInset*(1-t) - tipInset*t,
            (squareProfile.arch*(1-across**2) + squareProfile.curve*length*t*t)*.5 - side*(.012+.01*t));
        } else {
          position.push(x, (t-.5)*length, .13*(1-Math.pow(2*s-1,2)) + .035*Math.sin(t*Math.PI) - side*.035);
        }
        uv.push(side ? .94 + s*.04 : .02 + s*.86, side ? .02+t*.96 : .02+(1-t)*.96);
      }
    }
  }
  const stride=segments+1, layer=stride*stride;
  const front=[], back=[];
  for(let j=0;j<segments;j++) for(let i=0;i<segments;i++) {
    const a=j*stride+i,b=a+1,c=a+stride,d=c+1;
    front.push(a,b,c,b,d,c);
    back.push(a+layer,c+layer,b+layer,b+layer,c+layer,d+layer);
  }
  const perimeter=[];
  for(let i=0;i<segments;i++) perimeter.push(i);
  for(let j=0;j<segments;j++) perimeter.push(j*stride+segments);
  for(let i=segments;i>0;i--) perimeter.push(segments*stride+i);
  for(let j=segments;j>0;j--) perimeter.push(j*stride);
  // 薄边使用独立顶点法线，避免边缘法线混入正面造成凹陷状反光；位置仍精确封口。
  const edgeStart=position.length/3;
  if(squareProfile) for(const source of perimeter) for(const offset of [source,source+layer]) {
    position.push(...position.slice(offset*3,offset*3+3));
    uv.push(...uv.slice(offset*2,offset*2+2));
  }
  for(let k=0;k<perimeter.length;k++) {
    if(squareProfile) {
      const a=edgeStart+k*2,b=edgeStart+((k+1)%perimeter.length)*2;
      back.push(a,a+1,b,b,a+1,b+1);
      continue;
    }
    const a=perimeter[k],b=perimeter[(k+1)%perimeter.length];
    back.push(a,a+layer,b,b,a+layer,b+layer);
  }
  indices.push(...front,...back);
  const normals=new Float32Array(position.length);
  for(let i=0;i<indices.length;i+=3) {
    const [a,b,c]=indices.slice(i,i+3).map(v=>v*3);
    const u=[position[b]-position[a],position[b+1]-position[a+1],position[b+2]-position[a+2]];
    const v=[position[c]-position[a],position[c+1]-position[a+1],position[c+2]-position[a+2]];
    const n=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]];
    for(const offset of [a,b,c]) for(let axis=0;axis<3;axis++) normals[offset+axis]+=n[axis];
  }
  for(let i=0;i<normals.length;i+=3) { const n=Math.hypot(...normals.slice(i,i+3)); for(let j=0;j<3;j++) normals[i+j]/=n||1; }
  const attr=(name,type,array)=>doc.createAccessor(name).setType(type).setArray(array).setBuffer(buffer);
  const p=attr('position','VEC3',new Float32Array(position));
  const n=attr('normal','VEC3',normals), t=attr('uv','VEC2',new Float32Array(uv));
  for(const [name,faces,color] of [['NailSurface',front,[.72,.35,.46,1]],['NailBack',back,[.68,.46,.43,1]]]) {
    const material=doc.createMaterial(name).setBaseColorFactor(color).setRoughnessFactor(.32).setMetallicFactor(.05);
    const primitive=doc.createPrimitive().setAttribute('POSITION',p).setAttribute('NORMAL',n).setAttribute('TEXCOORD_0',t)
      .setIndices(attr(name,'SCALAR',new Uint16Array(faces))).setMaterial(material);
    scene.addChild(doc.createNode(name).setMesh(doc.createMesh(name).addPrimitive(primitive)));
  }
  scene.addChild(doc.createNode('Decorations'));
  doc.getRoot().setDefaultScene(scene);
  return doc;
}
