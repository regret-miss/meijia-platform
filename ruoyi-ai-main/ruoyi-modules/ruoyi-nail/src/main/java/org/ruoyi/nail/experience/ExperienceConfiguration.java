package org.ruoyi.nail.experience;

import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.*;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.validation.annotation.Validated;
import java.util.Arrays;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(ExperienceConfiguration.Properties.class)
public class ExperienceConfiguration {
    @Data @Validated @ConfigurationProperties("nail.experience3d")
    public static class Properties {
        private boolean enabled=false, tripoEnabled=false, webxrEnabled=true, ktx2=false;
        private String nodeExecutable="node", workerScript="tools/nail-experience-worker/pipeline.mjs";
        private String tripoApiKey="", tripoModelVersion="P1-20260311";
        @Min(30) @Max(600) private int timeoutSeconds=120;
        @Min(60) @Max(3600) private int signedUrlTtlSeconds=900;
        @Min(1) @Max(10) private int maxActivePerTenant=3;
        @Min(0) @Max(5) private int maxRetries=1;
        /** Explicitly configured vendor download hosts; never derived from a client request. */
        private java.util.List<String> downloadHosts=java.util.List.of("tripo-data.rg1.data.tripo3d.com","tripo-data.cdn.bcebos.com");
    }
    @Bean public StartupCheck experienceStartupCheck(Properties p,Environment env) {return new StartupCheck(p,env);}
    record StartupCheck(Properties p,Environment env) {
        @PostConstruct public void check() {
            if(p.enabled && p.tripoEnabled && p.tripoApiKey.isBlank()) throw new IllegalStateException("TRIPO_API_KEY is required when Tripo is enabled");
            if(p.enabled && Arrays.stream(env.getActiveProfiles()).anyMatch(v->v.equals("prod")) && !p.ktx2)
                throw new IllegalStateException("Production 3D requires KTX2 worker tooling");
        }
    }
}
