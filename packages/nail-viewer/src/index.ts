import * as THREE from 'three';
import { OrbitControls } from 'three/addons/controls/OrbitControls.js';
import { RoomEnvironment } from 'three/addons/environments/RoomEnvironment.js';
import { OrientationController } from './orientation';
import { nailMesh } from './nailGeometry';
import { FinishAppearance, physicalSurface } from './finishAppearance.ts';
import type { ViewerOptions, ViewerManifest,Quality,FinishPreset,XrMode,BaseModel } from './types';
import { assetCandidates,FINISH_PRESETS,SURFACE_MESH_NAME } from './types';
export * from './types';
export * from './nailShape';
export { nailGeometry, nailMesh, nailSizeMm } from './nailGeometry';
export {OrientationController};

import { AssetLoader, disposeTree } from './assetLoader.ts';
export { AssetLoader, disposeTree, readAssetResource } from './assetLoader.ts';

/** Framework-independent runtime. React and Vue own only the controls and lifecycle. */
export class NailViewer {
  readonly renderer:THREE.WebGLRenderer;
  private scene=new THREE.Scene();
  private camera=new THREE.PerspectiveCamera(32,1,.001,100);
  private root=new THREE.Group();
  private controls:OrbitControls;
  private loader:AssetLoader;
  private environment:THREE.WebGLRenderTarget;
  private resizeObserver:ResizeObserver;
  private orientation:OrientationController;
  private abort?:AbortController;
  private revision=0;
  private disposed=false;
  private auto=false;
  private gyro=false;
  private paused=false;
  private lastFrame=0;
  private xrSession?:XRSession;
  private xrMode?:XrMode;
  private scaleMode:'REAL_SCALE'|'MUSEUM_SCALE'='REAL_SCALE';
  /** 当前展示的是不是程序化甲面（决定贴图的 UV 重复口径，见 texture()）。 */
  private builtIn=false;
  private appearance={roughness:.32,metallic:0};
  private finish:FinishPreset='GLOSS';
  private finishes=new Map<THREE.MeshPhysicalMaterial,FinishAppearance>();
  constructor(private host:HTMLElement,private options:ViewerOptions) {
    this.renderer=new THREE.WebGLRenderer({alpha:true,antialias:true,powerPreference:'default'});
    this.renderer.setPixelRatio(Math.min(devicePixelRatio,2));
    this.renderer.outputColorSpace=THREE.SRGBColorSpace;this.renderer.toneMapping=THREE.ACESFilmicToneMapping;
    this.renderer.toneMappingExposure=.88;host.appendChild(this.renderer.domElement);
    this.renderer.domElement.setAttribute('aria-label','可交互的穿戴甲立体预览');
    this.renderer.domElement.addEventListener('webglcontextlost',this.contextLost);
    this.controls=new OrbitControls(this.camera,this.renderer.domElement);this.controls.enableDamping=true;this.controls.enablePan=false;
    this.controls.minDistance=1.2;this.controls.maxDistance=6;this.controls.autoRotateSpeed=1;
    this.camera.position.set(0,.05,3.8);this.scene.add(this.root);
    const env=new RoomEnvironment();
    // 原房间灯都在高处，平缓甲面正视时反射不到灯。前方柔光箱提供随旋转移动的条形高光。
    const card=new THREE.Mesh(new THREE.BoxGeometry(7,7,.02),new THREE.MeshBasicMaterial({color:0x29232a}));
    card.position.set(0,0,4);env.add(card);
    for(const [x,y,z,width,height,intensity] of [[-1.1,.3,3,.55,4.5,8],[1.9,.5,3,.3,3,3]] as const){
      const softbox=new THREE.Mesh(new THREE.BoxGeometry(width,height,.02),new THREE.MeshLambertMaterial({color:0x000000,emissive:0xffffff,emissiveIntensity:intensity}));
      softbox.position.set(x,y,z);env.add(softbox);
    }
    const pmrem=new THREE.PMREMGenerator(this.renderer);this.environment=pmrem.fromScene(env,.015);env.dispose();pmrem.dispose();this.scene.environment=this.environment.texture;
    this.scene.environmentIntensity=.75;
    const light=new THREE.DirectionalLight(0xfff3e4,1.4);light.position.set(-3,2,4);this.scene.add(light,new THREE.HemisphereLight(0xffffff,0x6a3445,.35));
    this.loader=new AssetLoader(this.renderer,options.basisPath);
    this.orientation=new OrientationController(reason=>{this.stopGyro();options.onGyroStopped?.(reason);});
    this.resizeObserver=new ResizeObserver(()=>this.resize());this.resizeObserver.observe(host);this.resize();
    document.addEventListener('visibilitychange',this.visibility);this.renderer.setAnimationLoop(this.render);
  }
  private contextLost=(event:Event)=>{event.preventDefault();this.pause(true);this.options.onContextLost?.();};
  private resize(){const width=Math.max(1,this.host.clientWidth),height=Math.max(1,this.host.clientHeight);this.camera.aspect=width/height;this.camera.updateProjectionMatrix();this.renderer.setSize(width,height,false);}
  private render=(time:number)=>{if(this.disposed||this.paused||document.hidden)return;const delta=Math.min((time-this.lastFrame)/1000,.05);this.lastFrame=time;
    const angles=this.orientation.update();if(angles&&!this.xrSession)this.root.rotation.set(angles[0],angles[1],0);
    if(!this.xrSession)this.controls.update(delta);this.renderer.render(this.scene,this.camera);
  };
  private visibility=()=>{if(document.hidden&&this.gyro){this.stopGyro();this.options.onGyroStopped?.('已暂停体感，点击按钮可重新开启');}this.renderer.setAnimationLoop(document.hidden?null:this.render);};
  pause(paused:boolean){this.paused=paused;if(paused)this.stopGyro();}
  /**
   * 把一棵已就绪的对象树放进场景并归一化：按最长边缩到 1.6、居中。
   * GLB 与程序化甲面共用这一份（两处各写一遍必然会漂）。
   */
  private mount(object:THREE.Object3D) {
    const bounds=new THREE.Box3().setFromObject(object),size=bounds.getSize(new THREE.Vector3()),center=bounds.getCenter(new THREE.Vector3());
    if(bounds.isEmpty()||![size.x,size.y,size.z].every(Number.isFinite)||Math.max(size.x,size.y,size.z)===0)throw new Error('模型中没有可展示的内容');
    const scale=1.6/Math.max(size.x,size.y,size.z);object.scale.setScalar(scale);object.position.copy(center.multiplyScalar(-scale));
    this.releaseFinishes();
    const old=[...this.root.children];this.root.clear();this.root.add(object);old.forEach(disposeTree);
  }
  async load(manifest:ViewerManifest,quality:Quality) {
    this.abort?.abort();const controller=new AbortController();this.abort=controller;const revision=++this.revision;
    let lastError:unknown;
    for(const resource of assetCandidates(manifest,quality)) {
      try {
        const scene=await this.loader.load(resource,controller.signal);
        if(this.disposed||revision!==this.revision){disposeTree(scene);return false;}
        this.mount(scene);
        this.builtIn=false;this.upgradeSurfaceMaterial();this.applyScale();return true;
      }catch(error){if(controller.signal.aborted)return false;lastError=error;}
    }
    throw lastError;
  }
  /**
   * 用程序化甲面替代 GLB（方案 §2.7 的 12 甲型）。
   *
   * <p>甲型此前只有常量与标签、零资源，导致 3D 展示与 AR 试戴都只能拿球体占位
   * （球体 UV 与指甲 mask 不匹配，贴片会被 alphaTest 大面积裁掉）。
   * 这里直接用参数化几何建面：无需美术资源，12 甲型可即时切换，也不受清单里有没有资产的限制。
   * 会取消进行中的 GLB 加载，避免它稍后回来把甲面换掉。
   */
  // 保留宽度参数兼容调用；当前显示按包围盒归一化，不用于毫米标定。
  setBuiltInModel(model:BaseModel,_widthMm=12) {
    this.abort?.abort();this.revision++;
    const material=new THREE.MeshPhysicalMaterial({color:0xb66c79});
    // 材质直接建成 Physical（GLB 路径是 Standard→Physical 就地升级；程序化路径没必要绕一圈）
    this.mount(nailMesh(model,material));
    this.builtIn=true;this.setFinishPreset(this.finish);this.applyScale();
  }
  // 甲面材质内嵌在 GLB 里，这里就地升级为 MeshPhysicalMaterial，让 clearcoat/iridescence/anisotropy 可用，不写回资产。
  private upgradeSurfaceMaterial(){
    this.root.traverse(node=>{
      const mesh=node as THREE.Mesh;if(!mesh.isMesh||mesh.name!==SURFACE_MESH_NAME)return;
      const previous=mesh.material as THREE.MeshStandardMaterial;
      const material=physicalSurface(previous);
      mesh.material=material;
      // 贴图对象与新材质共享，只释放材质本身，避免贴图被提前销毁
      previous.dispose();
    });
    this.setFinishPreset(this.finish);
  }
  setFinishPreset(name:FinishPreset){
    const preset=FINISH_PRESETS[name];if(!preset)throw new Error('未知质感预设');
    this.finish=name;this.appearance={roughness:preset.roughness,metallic:preset.metallic};
    this.root.traverse(node=>{
      const mesh=node as THREE.Mesh;if(!mesh.isMesh||mesh.name!==SURFACE_MESH_NAME)return;
      const material=mesh.material as THREE.MeshPhysicalMaterial;
      let appearance=this.finishes.get(material);
      if(!appearance){
        // 金属各向异性需要连续切线，逐三角形求导会把高光切成块；不改变顶点或甲型轮廓。
        if(!mesh.geometry.getAttribute('tangent')&&mesh.geometry.index&&mesh.geometry.getAttribute('uv')&&mesh.geometry.getAttribute('normal'))mesh.geometry.computeTangents();
        mesh.geometry.computeBoundingBox();
        const size=mesh.geometry.boundingBox!.getSize(new THREE.Vector3());
        appearance=new FinishAppearance(material,this.builtIn,Math.max(.1,size.y/Math.max(size.x,.001)));
        this.finishes.set(material,appearance);
      }
      appearance.apply(name);
    });
  }
  hasReliefDetail(){return [...this.finishes.values()].some(appearance=>appearance.hasRelief);}
  private releaseFinishes(){this.finishes.forEach(appearance=>appearance.dispose());this.finishes.clear();}
  async texture(url:string) {
    const revision=this.revision;const texture=await new THREE.TextureLoader().loadAsync(url);
    if(this.disposed||revision!==this.revision){texture.dispose();return;}
    texture.colorSpace=THREE.SRGBColorSpace;texture.flipY=false;
    // 预览用贴图：只覆盖甲面 baseColor，其余材质属性在 upgradeSurfaceMaterial 里已从 GLB 复制保留。
    // 重复口径分两种：GLB 的 UV 只占了甲面的一部分（历史上按 .86/.96 对齐），
    // 而程序化甲面的 UV 就是 0~1 满铺，再套那份重复会平铺成一堆小图。
    if(this.builtIn){texture.repeat.set(1,1);texture.offset.set(0,0);}
    else{texture.repeat.set(1/.86,1/.96);texture.offset.set(-.02/.86,-.02/.96);}
    this.root.traverse(node=>{const mesh=node as THREE.Mesh;if(mesh.isMesh&&mesh.name===SURFACE_MESH_NAME){
      const material=mesh.material as THREE.MeshStandardMaterial;material.map?.dispose();material.map=texture;material.color.set(0xffffff);material.needsUpdate=true;
    }});this.setFinish(this.appearance.roughness,this.appearance.metallic);
  }
  setFinish(roughness:number,metallic:number){this.appearance={roughness,metallic};this.root.traverse(node=>{const mesh=node as THREE.Mesh;if(mesh.isMesh&&mesh.name===SURFACE_MESH_NAME){const mat=mesh.material as THREE.MeshStandardMaterial;mat.roughness=roughness;mat.metalness=metallic;}});}
  /**
   * 甲面几何摘要（顶点数 / 三角数 / 包围盒尺寸）。
   *
   * <p>给自动化断言用：三维场景没法从 DOM 查，而 WebGL 画布在 preserveDrawingBuffer=false 下
   * 合成之后 readPixels 恒为空，"几何到底换没换"只能问场景本身。
   * 也顺手能回答"资产是不是真的加载了"——GLB 与程序化甲面的摘要一眼可辨。
   */
  describeSurface():{vertices:number;triangles:number;size:[number,number,number]}|null {
    let summary:{vertices:number;triangles:number;size:[number,number,number]}|null=null;
    this.root.traverse(node=>{
      const mesh=node as THREE.Mesh;
      if(!mesh.isMesh||mesh.name!==SURFACE_MESH_NAME||summary)return;
      const geometry=mesh.geometry;geometry.computeBoundingBox();
      const size=new THREE.Vector3();geometry.boundingBox?.getSize(size);
      summary={vertices:geometry.getAttribute('position')?.count??0,triangles:geometry.index?geometry.index.count/3:0,size:[size.x,size.y,size.z]};
    });
    return summary;
  }
  setAutoRotate(value:boolean){this.auto=value;this.controls.autoRotate=value&&!this.gyro;}
  zoom(direction:number){if(this.xrSession)return;this.camera.position.multiplyScalar(direction>0?.88:1.12);this.controls.update();}
  rotate(x:number,y:number){this.root.rotation.x+=x;this.root.rotation.y+=y;}
  reset(){this.stopGyro();this.root.rotation.set(0,0,0);this.camera.position.set(0,.05,3.8);this.controls.target.set(0,0,0);this.controls.update();}
  async startGyro(){await this.orientation.start();if(this.disposed){this.orientation.stop();return;}this.gyro=true;this.controls.enabled=false;this.controls.autoRotate=false;}
  stopGyro(){this.orientation.stop();this.gyro=false;this.controls.enabled=true;this.controls.autoRotate=this.auto;this.root.rotation.set(0,0,0);}
  async supportsXR(mode:XrMode){try{return window.isSecureContext&&!!navigator.xr&&await navigator.xr.isSessionSupported(mode);}catch{return false;}}
  async enterXR(mode:XrMode){if(!await this.supportsXR(mode))throw new Error(mode==='immersive-ar'?'当前设备不支持手机 AR 取景':'当前设备不支持头显体验');this.stopGyro();this.renderer.xr.enabled=true;
    const session=await navigator.xr!.requestSession(mode,{optionalFeatures:['local-floor']});
    if(this.disposed){await session.end();return;}this.xrSession=session;this.xrMode=mode;
    session.addEventListener('end',()=>{this.xrSession=undefined;this.xrMode=undefined;this.applyScale();this.reset();},{once:true});
    await this.renderer.xr.setSession(session);this.applyScale();
  }
  setScale(mode:'REAL_SCALE'|'MUSEUM_SCALE'){this.scaleMode=mode;this.applyScale();}
  private applyScale(){
    if(!this.xrSession){this.root.scale.setScalar(1);this.root.position.set(0,0,0);return;}
    if(this.xrMode==='immersive-ar'){this.root.scale.setScalar(.015);this.root.position.set(0,-.08,-.4);return;}
    this.root.scale.setScalar(this.scaleMode==='REAL_SCALE'?.015:.28);this.root.position.set(0,1.35,-.65);
  }
  screenshot(){this.renderer.render(this.scene,this.camera);return new Promise<Blob>((resolve,reject)=>this.renderer.domElement.toBlob(blob=>blob?resolve(blob):reject(new Error('截图失败')),'image/png'));}
  dispose(){if(this.disposed)return;this.disposed=true;this.revision++;this.abort?.abort();void this.xrSession?.end();this.orientation.stop();this.resizeObserver.disconnect();document.removeEventListener('visibilitychange',this.visibility);this.renderer.domElement.removeEventListener('webglcontextlost',this.contextLost);this.renderer.setAnimationLoop(null);this.controls.dispose();this.releaseFinishes();disposeTree(this.root);this.environment.dispose();this.loader.dispose();this.renderer.dispose();this.renderer.forceContextLoss();this.renderer.domElement.remove();}
}
