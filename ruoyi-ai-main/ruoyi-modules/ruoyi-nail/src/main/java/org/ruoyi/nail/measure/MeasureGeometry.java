package org.ruoyi.nail.measure;

import java.util.ArrayList;
import java.util.List;

/**
 * 测量几何工具：min-area rect 与像素标定。口径对齐 Python PoC（m0_measure.py 用
 * cv2.minAreaRect——PCA 对轮廓离群点敏感，2026-09-20 实测 11.9% 误差，弃用）。
 *
 * <p>纯 Java 实现：mask 前景点集 → Andrew 单调链凸包 → 旋转卡壳逐边取最小外接矩形。
 * 无 OpenCV 依赖，与 MeasureDecoder 同一"可独立验证"的原则。
 */
public final class MeasureGeometry {
    private MeasureGeometry() {}

    /** 最小外接矩形（cv2.minAreaRect 同义）：中心 + 宽高 + 旋转角。 */
    public record Rect(double cx, double cy, double width, double height, double angleDeg) {
        /** 短边 = 甲宽，长边 = 甲长（口径 = 脚本的最小外接矩形短边，§5.1）。 */
        public double minSide() { return Math.min(width, height); }
        public double maxSide() { return Math.max(width, height); }
    }

    /**
     * 对 mask（行优先位图）求最小外接矩形。
     *
     * <p>口径：前景点用整数索引 (x, y)——与 m0_measure.py 把 mask 索引直接喂给
     * cv2.minAreaRect 完全一致（点云跨度，不含像素本体 +1）。此口径经 M0 PoC
     * 端到端验证，改动即产生系统性偏差，必须连 Python 侧一起重对拍。
     */
    public static Rect minAreaRect(boolean[] mask, int width, int height) {
        List<double[]> points = new ArrayList<>();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (mask[y * width + x]) {
                    points.add(new double[]{x, y});
                }
            }
        }
        return minAreaRect(points);
    }

    public static Rect minAreaRect(List<double[]> points) {
        if (points.isEmpty()) {
            return null;
        }
        List<double[]> hull = convexHull(points);
        double bestArea = Double.POSITIVE_INFINITY;
        Rect best = null;
        for (int i = 0; i < hull.size(); i++) {
            double[] a = hull.get(i);
            double[] b = hull.get((i + 1) % hull.size());
            double dx = b[0] - a[0];
            double dy = b[1] - a[1];
            double length = Math.hypot(dx, dy);
            if (length < 1e-12) {
                continue;
            }
            // 边方向 d 与法向 n：把凸包全部顶点投影到这两个轴上取极值
            double ux = dx / length;
            double uy = dy / length;
            double minT = Double.POSITIVE_INFINITY;
            double maxT = Double.NEGATIVE_INFINITY;
            double minS = Double.POSITIVE_INFINITY;
            double maxS = Double.NEGATIVE_INFINITY;
            for (double[] p : hull) {
                double t = p[0] * ux + p[1] * uy;
                double s = -p[0] * uy + p[1] * ux;
                minT = Math.min(minT, t);
                maxT = Math.max(maxT, t);
                minS = Math.min(minS, s);
                maxS = Math.max(maxS, s);
            }
            double w = maxT - minT;
            double h = maxS - minS;
            double area = w * h;
            if (area < bestArea) {
                bestArea = area;
                // 中心点回原图坐标：投影中点 (tMid, sMid) → (tMid*ux - sMid*uy, tMid*uy + sMid*ux)
                double tMid = (minT + maxT) / 2;
                double sMid = (minS + maxS) / 2;
                double cx = tMid * ux - sMid * uy;
                double cy = tMid * uy + sMid * ux;
                double angle = Math.toDegrees(Math.atan2(uy, ux));
                // 归一到 (-90, 90]，让客户端渲染时不需要处理等价角度
                if (angle > 90) angle -= 180;
                if (angle <= -90) angle += 180;
                best = new Rect(cx, cy, w, h, angle);
            }
        }
        return best;
    }

    /** Andrew 单调链凸包（输入点数 = mask 面积，通常几千点）。 */
    static List<double[]> convexHull(List<double[]> points) {
        List<double[]> sorted = new ArrayList<>(points);
        sorted.sort((p, q) -> p[0] != q[0] ? Double.compare(p[0], q[0]) : Double.compare(p[1], q[1]));
        int n = sorted.size();
        double[][] hull = new double[2 * n][];
        int k = 0;
        for (double[] p : sorted) { // 下链
            while (k >= 2 && cross(hull[k - 2], hull[k - 1], p) <= 0) k--;
            hull[k++] = p;
        }
        for (int i = n - 2, t = k + 1; i >= 0; i--) { // 上链
            double[] p = sorted.get(i);
            while (k >= t && cross(hull[k - 2], hull[k - 1], p) <= 0) k--;
            hull[k++] = p;
        }
        List<double[]> out = new ArrayList<>(k);
        for (int i = 0; i < k - 1; i++) out.add(hull[i]); // 末点与首点重复
        return out;
    }

    private static double cross(double[] o, double[] a, double[] b) {
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
    }

    /**
     * 用户拖线标定 → pixelsPerMM（§5.3：换算唯一入口在后端）。
     * 线段两端点在应用 EXIF 后的原图像素坐标系里。
     */
    public static double pixelsPerMm(double x1, double y1, double x2, double y2, double knownMm) {
        double lengthPx = Math.hypot(x2 - x1, y2 - y1);
        return lengthPx / knownMm;
    }

    /** 框内位图 → 64×64 位图（最近邻），打包成行优先比特再 Base64，给前端画预置框吸附用。 */
    public static String maskBits(boolean[] mask, int maskWidth, int maskHeight,
                                  float[] box, int imageWidth, int imageHeight,
                                  int targetSize) {
        int left = Math.max(0, (int) box[0]);
        int top = Math.max(0, (int) box[1]);
        int right = Math.min(imageWidth, (int) Math.ceil(box[2]));
        int bottom = Math.min(imageHeight, (int) Math.ceil(box[3]));
        int cropW = Math.max(1, right - left);
        int cropH = Math.max(1, bottom - top);
        byte[] bits = new byte[(targetSize * targetSize + 7) / 8];
        for (int ty = 0; ty < targetSize; ty++) {
            int sy = left != right ? top + Math.min(cropH - 1, ty * cropH / targetSize) : top;
            for (int tx = 0; tx < targetSize; tx++) {
                int sx = top != bottom ? left + Math.min(cropW - 1, tx * cropW / targetSize) : left;
                if (mask[sy * maskWidth + sx]) {
                    int index = ty * targetSize + tx;
                    bits[index / 8] |= (byte) (1 << (index % 8));
                }
            }
        }
        return java.util.Base64.getEncoder().encodeToString(bits);
    }
}
