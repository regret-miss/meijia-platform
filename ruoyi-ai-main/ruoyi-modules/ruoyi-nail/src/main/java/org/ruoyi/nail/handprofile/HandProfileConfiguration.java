package org.ruoyi.nail.handprofile;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.consumer.mapper.*;
import org.ruoyi.nail.consumer.service.*;
import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import java.time.Clock;

@Configuration(proxyBeanMethods=false)
@org.mybatis.spring.annotation.MapperScan(basePackageClasses=HandProfileMapper.class,annotationClass=org.apache.ibatis.annotations.Mapper.class)
@ConditionalOnProperty(prefix="nail.consumer",name="enabled",havingValue="true")
public class HandProfileConfiguration {
    @Bean HandProfileSupport handProfileSupport(ConsumerIdentityMapper identities,Validator validator,ObjectMapper json){return new HandProfileSupport(identities,validator,json,Clock.systemUTC());}
    @Bean HandProfileQueries handProfileQueries(HandProfileMapper mapper,HandProfileSupport support){return new HandProfileQueries(mapper,support);}
    @Bean HandPhotoImage handPhotoImage(StyleImageValidator images){return new HandPhotoImage(images);}
    @Bean HandObjectLifecycle handObjectLifecycle(HandObjectMapper mapper,HandProfileStorage storage,HandProfileSupport support){return new HandObjectLifecycle(mapper,storage,support);}
    @Bean HandObjectJob handObjectJob(HandObjectLifecycle lifecycle){return new HandObjectJob(lifecycle);}
    @Bean HandProfileService handProfileService(HandProfileMapper mapper,ConsumerMutationService mutations,ConsumerConsentService consents,HandProfileSupport support,HandProfileQueries queries){return new HandProfileService(mapper,mutations,consents,support,queries);}
    @Bean HandProfileReviewService handProfileReviewService(HandProfileMapper mapper,HandProfileSupport support,HandProfileQueries queries,ConsumerIdentityMapper identities,ConsumerAccessMapper access,ConsumerConsentService consents){return new HandProfileReviewService(mapper,support,queries,identities,access,consents);}
    @Bean HandPhotoService handPhotoService(HandProfileMapper mapper,HandObjectMapper objects,HandObjectLifecycle lifecycle,HandProfileStorage storage,HandPhotoImage images,
        HandProfileSupport support,HandProfileQueries queries,ConsumerConsentService consents,ConsumerMutationService mutations,ConsumerAccessMapper access,
        @Value("${nail.hand-profile.retention-days:30}") int retentionDays){return new HandPhotoService(mapper,objects,lifecycle,storage,images,support,queries,consents,mutations,access,retentionDays);}
}
