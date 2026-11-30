package org.ruoyi.nail.tryon;

import org.ruoyi.nail.measure.MeasureDecoder;
import org.ruoyi.nail.measure.MeasureGeometry;
import java.util.ArrayList;
import java.util.List;
import static org.ruoyi.nail.tryon.FreezeTypes.*;

/** 受控单手拍摄质检，不做NMS、不输出毫米。每枚返回框内256²位图。 */
public final class FreezeGeometry {
    private FreezeGeometry() {}
    public static Result result(int width,int height,List<MeasureDecoder.Detection> detections) {
        if(detections.size()!=5) throw new IllegalStateException("RETAKE_PHOTO");
        List<Nail> nails=new ArrayList<>();
        for(var d:detections){
            int left=Math.max(0,(int)Math.floor(d.box[0])),top=Math.max(0,(int)Math.floor(d.box[1]));
            int right=Math.min(width,(int)Math.ceil(d.box[2])),bottom=Math.min(height,(int)Math.ceil(d.box[3]));
            if(left<=0||top<=0||right>=width||bottom>=height||right<=left||bottom<=top||d.maskArea()==0)
                throw new IllegalStateException("RETAKE_PHOTO");
            var box=List.of(left,top,right,bottom);
            if(nails.stream().anyMatch(n->n.box().equals(box))) throw new IllegalStateException("RETAKE_PHOTO");
            float[] crop={left,top,right,bottom};
            nails.add(new Nail(nails.size(),d.score,box,256,256,
                MeasureGeometry.maskBits(d.mask,d.maskWidth,d.maskHeight,crop,width,height,256)));
        }
        return new Result(width,height,List.copyOf(nails),List.of());
    }
}
