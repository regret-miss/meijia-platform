package org.ruoyi.nail.culture.config;

import lombok.Getter;
import lombok.Setter;
import org.ruoyi.nail.culture.domain.LicenseTerms;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.LinkedHashMap;
import java.util.Map;

/** Public catalog scopes are controlled by the server, never by request-supplied tenant/region/channel. */
@Getter @Setter
@ConfigurationProperties("nail.culture")
public class CultureProperties {
    private Map<String, PublicationScope> sites = new LinkedHashMap<>();
    public record PublicationScope(String region, LicenseTerms.Channel channel) { }
}
