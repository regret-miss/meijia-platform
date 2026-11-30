export class OrientationController {
  private baseline?:[number,number];
  private target:[number,number]=[0,0];
  private current:[number,number]=[0,0];
  private timeout?:ReturnType<typeof setTimeout>;
  private active=false;
  constructor(private onStop:(reason:string)=>void) {}
  static supported(){return window.isSecureContext&&'DeviceOrientationEvent' in window;}
  async start() {
    if(!OrientationController.supported())throw new Error('此设备暂不支持手机体感浏览，请拖动旋转');
    const event=DeviceOrientationEvent as typeof DeviceOrientationEvent & {requestPermission?:()=>Promise<string>};
    if(event.requestPermission&&await event.requestPermission()!=='granted')throw new Error('体感权限未开启，仍可拖动旋转');
    this.stop();this.active=true;this.baseline=undefined;
    window.addEventListener('deviceorientation',this.handle);
    this.timeout=setTimeout(()=>{if(!this.baseline){this.stop();this.onStop('没有收到方向传感器数据，已恢复拖动旋转');}},2500);
  }
  private handle=(event:DeviceOrientationEvent)=>{
    if(event.beta===null||event.gamma===null)return;
    this.baseline??=[event.beta,event.gamma];
    const angle=((screen.orientation?.angle||0)*Math.PI)/180;
    const pitch=event.beta-this.baseline[0],yaw=event.gamma-this.baseline[1];
    this.target=[Math.max(-.55,Math.min(.55,(pitch*Math.cos(angle)-yaw*Math.sin(angle))*.014)),Math.max(-.8,Math.min(.8,(yaw*Math.cos(angle)+pitch*Math.sin(angle))*.018))];
  };
  update(){if(!this.active)return null;this.current=[this.current[0]+(this.target[0]-this.current[0])*.1,this.current[1]+(this.target[1]-this.current[1])*.1];return this.current;}
  stop(){this.active=false;clearTimeout(this.timeout);window.removeEventListener('deviceorientation',this.handle);this.current=[0,0];this.target=[0,0];}
}
