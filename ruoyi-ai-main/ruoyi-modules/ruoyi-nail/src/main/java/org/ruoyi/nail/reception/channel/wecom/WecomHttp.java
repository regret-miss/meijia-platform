package org.ruoyi.nail.reception.channel.wecom;

import java.util.Map;

/** 企微开放接口的 HTTP 出口；独立接口以便单元测试替换，不触网。 */
public interface WecomHttp {

    String get(String url);

    String postJson(String url, String jsonBody);

    class WecomHttpException extends RuntimeException {
        private final int statusCode;

        public WecomHttpException(int statusCode, String message) {
            super(message);
            this.statusCode = statusCode;
        }

        public int statusCode() {
            return statusCode;
        }
    }
}
