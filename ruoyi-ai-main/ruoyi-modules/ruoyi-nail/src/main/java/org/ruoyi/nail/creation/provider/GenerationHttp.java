package org.ruoyi.nail.creation.provider;

import java.util.Map;

/**
 * 图片生成的 HTTP 出口。独立成接口是为了：
 * 1. 单元测试可替换传输层，不触网；
 * 2. 生成请求与结果下载（模型返回临时 URL）走同一个出口，便于统一审计。
 */
public interface GenerationHttp {

    /** POST JSON 并返回响应体；非 2xx 抛 {@link GenerationHttpException}，携带状态码与响应摘要。 */
    String postJson(String url, Map<String, String> headers, String jsonBody);

    /** 下载二进制内容（如模型返回的临时图片 URL）。 */
    byte[] download(String url);

    class GenerationHttpException extends RuntimeException {
        private final int statusCode;

        public GenerationHttpException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }
}
