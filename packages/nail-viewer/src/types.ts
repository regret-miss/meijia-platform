export type Quality = 'STANDARD' | 'LITE';
export type AssetType = 'QUICK_TEXTURED' | 'RELIEF_ENHANCED' | 'TRIPO_HERO' | 'FIXED_FALLBACK';
export interface AssetResource {url:string;bytes?:number;sha256?:string;geometryCompression?:string;textureCompression?:string}
export interface ViewerManifest {schemaVersion:string;assetId:string;assetType:AssetType;standard:AssetResource;lite:AssetResource;posterUrl:string;disclaimer:string;modes:{orbit:boolean;gyro:boolean;webxr:boolean}}
export interface ViewerOptions {basisPath:string;onContextLost?:()=>void;onGyroStopped?:(reason:string)=>void}
/** WebXR 会话模式：头显沉浸式 VR / 手机 AR 取景器（方案 §2.9） */
export type XrMode='immersive-vr'|'immersive-ar';
export const DISCLAIMER='3D 模型仅用于视觉体验，不代表实物尺寸或生产结构';
/** 甲面网格/材质名：viewer 与 Node 管线（geometry.mjs 生成、pipeline.mjs 读取）之间的契约，改名会导致贴图与质感设置全部失效 */
export const SURFACE_MESH_NAME='NailSurface';
export type FinishPreset='GLOSS'|'MATTE'|'GOLD'|'GLITTER'|'RELIEF';
/**
 * 质感预设，参数口径见最终方案 §2.6。未列出的增强参数一律取 0（关闭）。
 * roughness/metallic 与 Node 管线 materials.mjs 的 PROFILES 同源，改一处必须同步另一处。
 */
export const FINISH_PRESETS:Record<FinishPreset,{roughness:number;metallic:number;clearcoat:number;clearcoatRoughness:number;iridescence?:number;iridescenceIOR?:number;anisotropy?:number}>={
  GLOSS:{roughness:.32,metallic:0,clearcoat:1,clearcoatRoughness:.12},
  MATTE:{roughness:.68,metallic:0,clearcoat:0,clearcoatRoughness:0},
  GOLD:{roughness:.24,metallic:.8,clearcoat:0,clearcoatRoughness:0,anisotropy:.6},
  GLITTER:{roughness:.28,metallic:.4,clearcoat:0,clearcoatRoughness:0,iridescence:.8,iridescenceIOR:1.3},
  RELIEF:{roughness:.36,metallic:.05,clearcoat:0,clearcoatRoughness:0},
};
export const FINISH_LABELS:Record<FinishPreset,string>={GLOSS:'亮面',MATTE:'磨砂',GOLD:'金属',GLITTER:'闪粉',RELIEF:'浮雕'};
export const MODELS = ['SQUARE_SHORT','SQUARE_MEDIUM','SQUARE_LONG','OVAL_SHORT','OVAL_MEDIUM','OVAL_LONG','ALMOND_SHORT','ALMOND_MEDIUM','ALMOND_LONG','COFFIN_MEDIUM','STILETTO_LONG','ROUND_SHORT','SQUARE_SLENDER_LONG','OVAL_SLENDER_LONG'] as const;
export type BaseModel=typeof MODELS[number];
export const MODEL_LABELS:Record<BaseModel,string>={SQUARE_SHORT:'短方圆',SQUARE_MEDIUM:'中方圆',SQUARE_LONG:'长方圆',OVAL_SHORT:'短椭圆',OVAL_MEDIUM:'中椭圆',OVAL_LONG:'长椭圆',ALMOND_SHORT:'短杏仁',ALMOND_MEDIUM:'中杏仁',ALMOND_LONG:'长杏仁',COFFIN_MEDIUM:'中棺形',STILETTO_LONG:'长尖形',ROUND_SHORT:'短圆形',SQUARE_SLENDER_LONG:'细长方圆',OVAL_SLENDER_LONG:'细长椭圆'};
export function deviceQuality():Quality {
  const n=navigator as Navigator & {deviceMemory?:number;connection?:{saveData?:boolean;effectiveType?:string}};
  return (n.deviceMemory&&n.deviceMemory<=4)||n.connection?.saveData||['slow-2g','2g','3g'].includes(n.connection?.effectiveType||'')?'LITE':'STANDARD';
}
export function assetCandidates(manifest:ViewerManifest,quality:Quality) {
  return quality==='LITE'?[manifest.lite]:[manifest.standard,manifest.lite].filter((v,i,a)=>a.findIndex(x=>x.url===v.url)===i);
}
