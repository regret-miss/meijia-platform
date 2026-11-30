package org.ruoyi.nail.creation.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.mybatis.spring.annotation.MapperScan;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.security.ConsumerSiteResolver;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.creation.config.CreationProperties;
import org.ruoyi.nail.creation.mapper.CreationReferenceMapper;
import org.ruoyi.nail.creation.mapper.CreationTaskMapper;
import org.ruoyi.nail.creation.media.CreationMediaStorage;
import org.ruoyi.nail.creation.service.CreationPromptCompiler;
import org.ruoyi.nail.creation.service.CreationTaskDispatcher;
import org.ruoyi.nail.culture.service.CultureContentService;
import org.ruoyi.nail.culture.service.CulturePublicCatalog;
import org.ruoyi.nail.culture.service.CultureLicenseService;
import org.ruoyi.nail.handprofile.HandProfileMapper;
import org.ruoyi.nail.handprofile.HandProfileSupport;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@org.springframework.boot.context.properties.EnableConfigurationProperties(ConsumerDesignProperties.class)
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = ConsumerDesignMapper.class, annotationClass = org.apache.ibatis.annotations.Mapper.class)
public class ConsumerDesignConfiguration {
    @Bean DesignSupport designSupport(ConsumerIdentityMapper identities, Validator validator, ObjectMapper json) {
        return new DesignSupport(identities, validator, json);
    }
    @Bean DesignBriefService designBriefService(HandProfileMapper hands, HandProfileSupport support,
        ConsumerSiteResolver sites, CulturePublicCatalog catalog, CultureContentService culture, CultureLicenseService licenses) {
        return new DesignBriefService(hands, support, sites, catalog, culture, licenses);
    }
    @Bean DesignTaskFactory designTaskFactory(CreationProperties properties, CreationPromptCompiler prompts) {
        return new DesignTaskFactory(properties, prompts);
    }
    @Bean DesignTaskSubmission designTaskSubmission(CreationTaskDispatcher dispatcher) { return new DesignTaskSubmission(dispatcher); }
    @Bean DesignSnapshots designSnapshots(DesignSupport support) { return new DesignSnapshots(support); }
    @Bean DesignBudgetService designBudgetService(DesignBudgetMapper mapper, ConsumerDesignMapper sessions, ConsumerDesignProperties properties) {
        return new DesignBudgetService(mapper,sessions,properties,java.time.Clock.systemUTC());
    }
    @Bean DesignBudgetPolicy designBudgetPolicy(DesignBudgetService budget) { return new DesignBudgetPolicy(budget); }
    @Bean DesignHandoffService designHandoffService(DesignBudgetMapper mapper,ConsumerDesignMapper sessions,DesignSupport support) {
        return new DesignHandoffService(mapper,sessions,support);
    }
    @Bean DesignQueries designQueries(ConsumerDesignMapper mapper, DesignSupport support, DesignBriefService briefs, CreationMediaStorage media,
        DesignAttemptMapper attempts, DesignSnapshots snapshots, ConsumerDesignProperties policy) {
        return new DesignQueries(mapper, support, briefs, media, attempts, snapshots, policy);
    }
    @Bean ConsumerDesignSessionService consumerDesignSessionService(ConsumerDesignMapper mapper, DesignSupport support,
        DesignBriefService briefs, ConsumerMutationService mutations, DesignGenerationService generation, DesignQueries queries) {
        return new ConsumerDesignSessionService(mapper, support, briefs, mutations, generation, queries);
    }
    @Bean DesignVersionService designVersionService(ConsumerDesignMapper mapper, DesignSupport support, DesignBriefService briefs,
        ConsumerMutationService mutations, DesignQueries queries, DesignAttemptMapper attempts, DesignSnapshots snapshots) {
        return new DesignVersionService(mapper, support, briefs, mutations, queries, attempts, snapshots);
    }
    @Bean DesignGenerationService designGenerationService(ConsumerDesignMapper sessions, DesignAttemptMapper attempts,
        CreationTaskMapper tasks, ObjectProvider<CreationReferenceMapper> references, DesignTaskFactory factory,
        DesignTaskSubmission submission, DesignBriefService briefs, DesignSupport support,
        CreationProperties creation, ConsumerDesignProperties policy) {
        return new DesignGenerationService(sessions, attempts, tasks, references.getIfAvailable(), factory,
            submission, briefs, support, creation, policy);
    }
    @Bean DesignRevisionService designRevisionService(ConsumerDesignMapper sessions, ConsumerMutationService mutations,
        DesignSupport support, DesignBriefService briefs, DesignGenerationService generation, DesignQueries queries) {
        return new DesignRevisionService(sessions, mutations, support, briefs, generation, queries);
    }
}
