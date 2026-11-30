package org.ruoyi.nail.consumer.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.shared.exception.NailErrorCode;
import org.ruoyi.nail.shared.request.NailRequestIds;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import java.util.Set;

/** Independent route guard even when @SaIgnore exempts consumer controllers from admin auth. */
@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class ConsumerWebConfiguration implements WebMvcConfigurer {
    public static final String PRINCIPAL_ATTRIBUTE = "nail.consumer.principal";
    public static final String REQUEST_ID_ATTRIBUTE = "nail.consumer.request-id";
    private static final Set<String> ANONYMOUS_POST = Set.of(
        "/open/nail/auth/wechat-mini/login",
        "/open/nail/auth/wechat-mini/authorize",
        "/open/nail/auth/sms/send",
        "/open/nail/auth/sms/login");
    private final ObjectProvider<ConsumerSessions> sessions;

    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                ConsumerSessions facade = sessions.getIfAvailable();
                if (facade == null) throw new NailBusinessException(NailErrorCode.CONSUMER_DISABLED);
                String requestId = Set.of("GET", "HEAD", "OPTIONS").contains(request.getMethod())
                    ? NailRequestIds.forRead(request.getHeader("X-Request-Id"))
                    : NailRequestIds.requireValid(request.getHeader("X-Request-Id"));
                request.setAttribute(REQUEST_ID_ATTRIBUTE, requestId);
                response.setHeader("X-Request-Id", requestId);
                String path = request.getRequestURI().substring(request.getContextPath().length());
                boolean publicAgreement = "GET".equals(request.getMethod()) && "/open/nail/agreements/current".equals(path);
                boolean privacyReceipt = "GET".equals(request.getMethod()) && path.matches("/open/nail/privacy/receipts/[0-9]+");
                boolean publicCulture = "GET".equals(request.getMethod())
                    && path.matches("/open/nail/culture/elements(?:/[0-9]+(?:/image)?)?");
                boolean publicCommunity = "GET".equals(request.getMethod())
                    && (path.matches("/open/nail/community/(?:posts(?:/[0-9]+)?|topics)")
                        || path.matches("/open/nail/products(?:/[0-9]+)?")
                        || path.matches("/open/nail/banners")
                        || path.matches("/open/nail/media/[a-zA-Z0-9._-]+")
                        || path.matches("/open/nail/report/share/[a-zA-Z0-9_-]+"));
                if (publicCommunity) {
                    if (request.getHeader(ConsumerSessions.TOKEN_HEADER) != null) {
                        try { request.setAttribute(PRINCIPAL_ATTRIBUTE, facade.current()); } catch (Exception ignored) { }
                    }
                    return true;
                }
                if (!("POST".equals(request.getMethod()) && ANONYMOUS_POST.contains(path)) && !publicAgreement && !privacyReceipt && !publicCulture) {
                    request.setAttribute(PRINCIPAL_ATTRIBUTE, facade.current());
                }
                return true;
            }
        }).addPathPatterns("/open/nail/**").order(-100);
    }
}
