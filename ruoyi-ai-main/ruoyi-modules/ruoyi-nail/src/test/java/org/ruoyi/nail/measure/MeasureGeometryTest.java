package org.ruoyi.nail.measure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 几何口径对拍：minAreaRect 必须与 cv2.minAreaRect 同义（§5.1 口径），标定换算是红线。 */
@Tag("dev")
class MeasureGeometryTest {

    private static boolean[] rectMask(int x0, int y0, int x1, int y1, int w) {
        boolean[] mask = new boolean[w * w];
        for (int y = y0; y < y1; y++)
            for (int x = x0; x < x1; x++)
                mask[y * w + x] = true;
        return mask;
    }

    @Test
    @DisplayName("轴对齐矩形的宽高与中心（cv2 点云口径）")
    void axisAlignedRect() {
        // mask 覆盖 x∈[10,21]、y∈[20,26]；整数点云跨度 = 21-10=11、26-20=6（与 cv2.minAreaRect 同口径）
        MeasureGeometry.Rect rect = MeasureGeometry.minAreaRect(rectMask(10, 20, 22, 27, 100), 100, 100);
        assertNotNull(rect);
        assertEquals(15.5, rect.cx(), 1e-9);
        assertEquals(23.0, rect.cy(), 1e-9);
        assertEquals(6.0, rect.minSide(), 1e-6);
        assertEquals(11.0, rect.maxSide(), 1e-6);
    }

    @Test
    @DisplayName("旋转 45 度的细长矩形走对角线")
    void diagonalStrip() {
        boolean[] mask = new boolean[100 * 100];
        for (int t = -20; t <= 20; t++) {
            int x = 50 + t;
            int y = 50 + t;
            mask[y * 100 + x] = true;
            mask[(y + 1) * 100 + x] = true;
        }
        MeasureGeometry.Rect rect = MeasureGeometry.minAreaRect(mask, 100, 100);
        assertNotNull(rect);
        double diagonal = rect.maxSide();
        assertTrue(diagonal > 53 && diagonal < 60, "对角线长度应≈(41+1)*√2≈59.4，实际 " + diagonal);
        assertTrue(rect.minSide() < 4, "细长矩形短边应接近像素阶梯，实际 " + rect.minSide());
        assertEquals(50.0, rect.cx(), 1.0);
        assertEquals(50.5, rect.cy(), 1.0);
    }

    @Test
    @DisplayName("空白位图返回 null")
    void emptyMask() {
        assertNull(MeasureGeometry.minAreaRect(new boolean[64 * 64], 64, 64));
    }

    @Test
    @DisplayName("标定换算是简单比例")
    void calibrationRatio() {
        // 100px 对应 10mm → 10 px/mm
        assertEquals(10.0, MeasureGeometry.pixelsPerMm(0, 0, 100, 0, 10), 1e-9);
        assertEquals(10.0, MeasureGeometry.pixelsPerMm(3, 4, 103, 4, 10), 1e-9, "平移不改变线段长度");
        assertEquals(5.0, MeasureGeometry.pixelsPerMm(0, 0, 30, 40, 10), 1e-9, "斜线按欧氏距离");
    }

    @Test
    @DisplayName("位图打包可无损还原")
    void maskBitsRoundTrip() {
        int w = 8, h = 8;
        boolean[] mask = new boolean[w * h];
        mask[0] = true;
        mask[9] = true;
        mask[63] = true;
        String bits = MeasureGeometry.maskBits(mask, w, h, new float[]{0, 0, w, h}, w, h, 8);
        byte[] raw = Base64.getDecoder().decode(bits);
        assertEquals(8, raw.length);
        assertEquals(1, raw[0] & 1, "第 0 位应置位");
        assertEquals(1, (raw[1] >> 1) & 1, "第 9 位应置位");
        assertEquals(1, (raw[7] >> 7) & 1, "第 63 位应置位");
        assertEquals(0, raw[3], "未置位字节保持 0");
    }

    @Test
    @DisplayName("共线点集退化稳定")
    void degenerateCollinear() {
        List<double[]> line = new ArrayList<>();
        for (int i = 0; i < 10; i++) line.add(new double[]{i, i});
        MeasureGeometry.Rect rect = MeasureGeometry.minAreaRect(line);
        assertNotNull(rect);
        assertEquals(0, rect.minSide(), 1e-9, "共线点集面积为 0");
    }
}
