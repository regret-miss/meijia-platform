import test from 'node:test';
import assert from 'node:assert/strict';
import { nailDocument } from '../geometry.mjs';
// 仓库级同步检查：只在测试读取前端纯数学源码，Worker 部署不依赖前端或 Three。
import { NAIL_PROFILES, nailSurface, nailBacking } from '../../../../packages/nail-viewer/src/nailShape.ts';

for(const [model,label] of [['SQUARE_SHORT','短方圆'],['SQUARE_LONG','长方圆']]) {
test(`${label}两档正反面逐点匹配前端，保留 Worker UV 方向和材质契约`, () => {
  for (const segments of [24,48]) {
    const doc=nailDocument(model,segments);
    const front=doc.getRoot().listMeshes().find(m=>m.getName()==='NailSurface').listPrimitives()[0];
    const back=doc.getRoot().listMeshes().find(m=>m.getName()==='NailBack').listPrimitives()[0];
    const expected=nailSurface(NAIL_PROFILES[model],{lengthSegments:segments,widthSegments:segments});
    const expectedBack=nailBacking(expected);
    const positions=front.getAttribute('POSITION').getArray(),uv=front.getAttribute('TEXCOORD_0').getArray();
    const layer=(segments+1)**2;
    for(let i=0;i<layer*3;i++) {
      assert.ok(Math.abs(positions[i]-expected.positions[i])<1e-7,`front ${i}`);
      assert.ok(Math.abs(positions[layer*3+i]-expectedBack.positions[i])<1e-7,`back ${i}`);
    }
    assert.deepEqual(Array.from(front.getIndices().getArray()),Array.from(expected.indices));
    for(let row=0;row<=segments;row++) for(let column=0;column<=segments;column++) {
      const at=(row*(segments+1)+column)*2;
      assert.ok(Math.abs(uv[at]-(.02+.86*column/segments))<1e-7);
      assert.ok(Math.abs(uv[at+1]-(.02+.96*(1-row/segments)))<1e-7);
    }
    assert.equal(front.getMaterial().getName(),'NailSurface');
    assert.equal(back.getMaterial().getName(),'NailBack');
    const faces=(front.getIndices().getCount()+back.getIndices().getCount())/3;
    assert.ok(faces<=(segments===24?5000:20000));
  }
});

test(`${label}薄壳封闭且边缘独立法线，正面无翻转/退化三角`, () => {
  for(const segments of [24,48]) {
  const layer=(segments+1)**2;
  const primitives=nailDocument(model,segments).getRoot().listMeshes().flatMap(m=>m.listPrimitives());
  const positions=primitives[0].getAttribute('POSITION').getArray();
  const normals=primitives[0].getAttribute('NORMAL').getArray();
  const frontNormals=new Float64Array(layer*3);
  const edges=new Map();
  const key=i=>Array.from(positions.slice(i*3,i*3+3)).map(x=>x.toFixed(7)).join(',');
  for(const primitive of primitives) {
    const indices=primitive.getIndices().getArray();
    for(let i=0;i<indices.length;i+=3) {
      const ids=Array.from(indices.slice(i,i+3));
      const [a,b,c]=ids.map(id=>Array.from(positions.slice(id*3,id*3+3)));
      const u=b.map((v,k)=>v-a[k]),v=c.map((n,k)=>n-a[k]);
      const n=[u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0]];
      assert.ok(Math.hypot(...n)>1e-10);
      if(primitive.getMaterial().getName()==='NailSurface') {
        assert.ok(n[2]>0);
        for(const id of ids) for(let axis=0;axis<3;axis++) frontNormals[id*3+axis]+=n[axis];
      }
      for(let j=0;j<3;j++) {
        const from=key(ids[j]),to=key(ids[(j+1)%3]);
        const edge=[from,to].sort().join('|'),record=edges.get(edge)||{count:0,direction:0};
        record.count++;record.direction+=from<to?1:-1;edges.set(edge,record);
      }
    }
  }
  for(const edge of edges.values()) assert.deepEqual(edge,{count:2,direction:0},'每条空间边由反向两面封口');
  // 长甲的合法曲率可使 z 分量小于 .9；检查与仅甲面计算的法线一致，直接检测薄边污染。
  for(let i=0;i<layer;i++) {
    const at=i*3,expected=frontNormals.slice(at,at+3),length=Math.hypot(...expected);
    const alignment=expected.reduce((sum,n,axis)=>sum+n*normals[at+axis],0)/length;
    assert.ok(alignment>1-1e-6,'正面法线不混入垂直薄边');
  }
  assert.equal(positions.length/3,2*layer+8*segments);
  }
});
}
