import * as THREE from 'three';
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js';
import { KTX2Loader } from 'three/addons/loaders/KTX2Loader.js';
import { MeshoptDecoder } from 'three/addons/libs/meshopt_decoder.module.js';
import type { AssetResource } from './types.ts';

export function disposeTree(root:THREE.Object3D) {
  const textures=new Set<THREE.Texture>(), materials=new Set<THREE.Material>(), geometries=new Set<THREE.BufferGeometry>();
  root.traverse(node=>{const mesh=node as THREE.Mesh;if(!mesh.isMesh)return;geometries.add(mesh.geometry);
    for(const mat of Array.isArray(mesh.material)?mesh.material:[mesh.material]) {materials.add(mat);for(const value of Object.values(mat))if(value instanceof THREE.Texture)textures.add(value);}
  });
  geometries.forEach(g=>g.dispose());materials.forEach(m=>m.dispose());textures.forEach(t=>{t.dispose();const bitmap=t.image as ImageBitmap|undefined;if(bitmap&&typeof bitmap.close==='function')bitmap.close();});
}

/** 3D 与 AR 共用同一套限额、完整性及内嵌资源校验。 */
export async function readAssetResource(resource:AssetResource,signal:AbortSignal) {
    const response=await fetch(resource.url,{signal,credentials:'omit'});if(!response.ok)throw new Error('模型资源暂不可用');
    const declared=Number(response.headers.get('content-length'));if(declared>15728640)throw new Error('模型资源超过大小限制');
    const reader=response.body?.getReader();if(!reader)throw new Error('无法读取模型');
    const chunks:Uint8Array[]=[];let size=0;
    while(true){const {done,value}=await reader.read();if(done)break;size+=value.byteLength;if(size>15728640){await reader.cancel();throw new Error('模型资源超过大小限制');}chunks.push(value);}
    const bytes=new Uint8Array(size);let offset=0;for(const chunk of chunks){bytes.set(chunk,offset);offset+=chunk.length;}
    if(resource.bytes&&resource.bytes!==size)throw new Error('模型大小校验失败');
    if(resource.sha256&&crypto.subtle){const sum=Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',bytes))).map(v=>v.toString(16).padStart(2,'0')).join('');if(sum!==resource.sha256)throw new Error('模型完整性校验失败');}
    // Reject network-capable glTF references even on an otherwise trusted manifest.
    const view=new DataView(bytes.buffer);if(size<20||view.getUint32(0,true)!==0x46546c67||view.getUint32(8,true)!==size)throw new Error('模型格式无效');
    let metadata:{buffers?:{uri?:string}[];images?:{uri?:string}[]};
    try{metadata=JSON.parse(new TextDecoder().decode(bytes.subarray(20,20+view.getUint32(12,true))));}catch{throw new Error('模型元数据解析失败');}
    if([...(metadata.buffers||[]),...(metadata.images||[])].some((v:{uri?:string})=>v.uri))throw new Error('模型包含外部资源');
    return bytes.buffer;
  }

export class AssetLoader {
  private readonly ktx: KTX2Loader;
  private readonly loader: GLTFLoader;

  constructor(renderer: THREE.WebGLRenderer, basisPath: string) {
    this.ktx = new KTX2Loader().setTranscoderPath(basisPath).detectSupport(renderer);
    this.loader = new GLTFLoader().setKTX2Loader(this.ktx).setMeshoptDecoder(MeshoptDecoder);
  }

  async load(resource: AssetResource, signal: AbortSignal): Promise<THREE.Group> {
    signal.throwIfAborted();
    const bytes = await readAssetResource(resource, signal);
    signal.throwIfAborted();
    const model = await this.loader.parseAsync(bytes, '');
    if (signal.aborted) {
      disposeTree(model.scene);
      signal.throwIfAborted();
    }
    return model.scene;
  }

  dispose() { this.ktx.dispose(); }
}
