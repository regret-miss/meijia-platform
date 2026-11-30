package org.ruoyi.nail.tryon;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.measure.MeasureDecoder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class FreezeGeometryTest {
    static MeasureDecoder.Detection detection(int index,int left,int top,int right,int bottom,int width,int height) throws Exception {
        boolean[] mask=new boolean[width*height];
        for(int y=top;y<bottom;y++)for(int x=left;x<right;x++)mask[y*width+x]=true;
        var constructor=MeasureDecoder.Detection.class.getDeclaredConstructor(int.class,float.class,float[].class,boolean[].class,int.class,int.class);
        constructor.setAccessible(true);
        return constructor.newInstance(index,.9f,new float[]{left,top,right,bottom},mask,width,height);
    }
    static List<MeasureDecoder.Detection> five(int width,int height) throws Exception {
        var out=new ArrayList<MeasureDecoder.Detection>();
        for(int i=0;i<5;i++)out.add(detection(i,20+i*60,50,50+i*60,110,width,height));
        return out;
    }
    @Test void packsFiveCroppedMasksInOriginalPixelCoordinates() throws Exception {
        var result=FreezeGeometry.result(400,400,five(400,400));
        assertEquals(5,result.nails().size());
        assertEquals(List.of(20,50,50,110),result.nails().getFirst().box());
        byte[] mask=Base64.getDecoder().decode(result.nails().getFirst().maskBits());
        assertEquals(8192,mask.length);
        for(byte value:mask)assertEquals((byte)255,value,"框内完整mask应该保留，不能出现位序反转或框偏移");
        assertTrue(result.qualityFlags().isEmpty());
    }
    @Test void partialHandAndDuplicateOrClippedNailsRequireRetake() throws Exception {
        var five=five(400,400);
        assertThrows(IllegalStateException.class,()->FreezeGeometry.result(400,400,five.subList(0,4)));
        var duplicate=new ArrayList<>(five);duplicate.set(4,five.getFirst());
        assertThrows(IllegalStateException.class,()->FreezeGeometry.result(400,400,duplicate));
        var clipped=new ArrayList<>(five);clipped.set(0,detection(0,0,20,20,100,400,400));
        assertThrows(IllegalStateException.class,()->FreezeGeometry.result(400,400,clipped));
    }
}
