package org.ruoyi.nail.consumer.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RedissonClient;
import org.ruoyi.nail.consumer.mapper.ConsumerIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerConsentMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerAddressMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerAccessMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMutationMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerPrivacyMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAssessmentMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeAddressMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeIdentityMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergeExecutionMapper;
import org.ruoyi.nail.consumer.mapper.ConsumerMergePrivacyMapper;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyScopeService;
import org.ruoyi.nail.consumer.privacy.ConsumerAccountDataContributor;
import org.ruoyi.nail.consumer.privacy.ConsumerDataContributor;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyService;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyProcessor;
import org.ruoyi.nail.consumer.privacy.ConsumerPrivacyJob;
import org.ruoyi.nail.consumer.provider.*;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.consumer.merge.*;
import org.ruoyi.nail.consumer.service.ConsumerIdentityService;
import org.ruoyi.nail.consumer.service.ConsumerContactLookup;
import org.ruoyi.nail.consumer.service.ConsumerSmsService;
import org.ruoyi.nail.consumer.service.ConsumerAgreementService;
import org.ruoyi.nail.consumer.service.ConsumerConsentService;
import org.ruoyi.nail.consumer.service.ConsumerAddressService;
import org.ruoyi.nail.consumer.service.ConsumerMutationService;
import org.ruoyi.nail.consumer.service.ConsumerOrderPromiseService;
import org.ruoyi.nail.consumer.service.ConsumerAuthenticationService;
import org.ruoyi.nail.handprofile.HandProfileMapper;
import org.ruoyi.nail.handprofile.HandProfilePrivacyContributor;
import org.ruoyi.nail.handprofile.HandProfileStorage;
import org.ruoyi.nail.consumer.service.ConsumerAuthAuditService;
import org.ruoyi.nail.trade.service.OrderService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ConsumerProperties.class)
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerModuleConfiguration {

    /**
     * 生产护栏：prod profile 下 provider=DEV 或 devEchoCode=true 会经匿名接口回显验证码，
     * 等于任意手机号可登录，必须拒绝启动。本地用 prod profile 联调时可显式设置
     * nail.consumer.sms.allow-dev-in-prod=true 放行。
     */
    @Bean
    SmartInitializingSingleton nailConsumerSmsDevProviderGuard(ConsumerProperties properties, Environment environment) {
        return () -> {
            ConsumerProperties.Sms sms = properties.getSms();
            if (isProdProfile(environment) && (sms.getProvider() == ConsumerProperties.Sms.Provider.DEV
                || sms.isDevEchoCode()) && !sms.isAllowDevInProd()) {
                throw new IllegalStateException("nail.consumer.sms.provider=DEV (or nail.consumer.sms.dev-echo-code=true)"
                    + " must not be used with the prod profile: configure the SMS4J provider or set"
                    + " nail.consumer.sms.allow-dev-in-prod=true for local trials only");
            }
        };
    }

    @Bean
    SmartInitializingSingleton nailConsumerWechatDevGuard(ConsumerProperties properties, Environment environment) {
        return () -> {
            ConsumerProperties.Wechat wx = properties.getWechat();
            if (isProdProfile(environment) && wx.isDevMockEnabled() && !wx.isAllowDevInProd()) {
                throw new IllegalStateException("nail.consumer.wechat.dev-mock-enabled=true must not be used in prod profile");
            }
        };
    }

    private static boolean isProdProfile(Environment environment) {
        return Arrays.stream(environment.getActiveProfiles()).anyMatch(profile -> profile.equals("prod"));
    }

    @Bean ConsumerMergeGuards consumerMergeGuards(java.util.List<ConsumerMergeGuard> guards, ConsumerProperties properties) {
        return new ConsumerMergeGuards(guards, properties.getMergeRequiredDomains());
    }
    @Bean ConsumerPrivacyScopeService consumerPrivacyScopeService(ConsumerIdentityMapper identities, ConsumerMergePrivacyMapper merges) {
        return new ConsumerPrivacyScopeService(identities, merges);
    }
    @Bean ConsumerMergeExecutionService consumerMergeExecutionService(ConsumerMergeScopeLocks locks, ConsumerMergeAssessmentService assessments,
        ConsumerMergeIdentityTransfer identities, ConsumerMergeAddressTransfer addresses, ConsumerMergeCommands commands,
        ConsumerMergeMapper requests, ConsumerMergeExecutionMapper mapper, ConsumerMergeAssessmentMapper facts, ConsumerDataCipher cipher, ConsumerMergeGuards guards) {
        return new ConsumerMergeExecutionService(locks, assessments, identities, addresses, commands, requests, mapper, facts, cipher, guards);
    }
    @Bean ConsumerMergeScopeLocks consumerMergeScopeLocks(ConsumerIdentityMapper identities, ConsumerMergeMapper requests) {
        return new ConsumerMergeScopeLocks(identities, requests);
    }
    @Bean ConsumerMergeIdentityTransfer consumerMergeIdentityTransfer(ConsumerMergeScopeLocks locks, ConsumerMergeIdentityMapper mapper,
        ConsumerDataCipher cipher) {
        return new ConsumerMergeIdentityTransfer(locks, mapper, cipher);
    }
    @Bean ConsumerMergeAddressTransfer consumerMergeAddressTransfer(ConsumerMergeAddressMapper addresses, ConsumerIdentityMapper identities,
        ConsumerMergeMapper requests, ConsumerDataCipher cipher) {
        return new ConsumerMergeAddressTransfer(addresses, identities, requests, cipher);
    }
    @Bean ConsumerMergeAssessmentService consumerMergeAssessmentService(ConsumerMergeMapper requests, ConsumerIdentityMapper identities,
        ConsumerMergeAssessmentMapper facts, ConsumerDataCipher cipher, ConsumerMergeGuards guards) {
        return new ConsumerMergeAssessmentService(requests, identities, facts, cipher, java.time.Clock.systemUTC(), guards);
    }

    @Bean ConsumerMergeCommands consumerMergeCommands(ConsumerMergeMapper mapper) { return new ConsumerMergeCommands(mapper); }

    @Bean ConsumerMergeProofService consumerMergeProofService(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities,
        ConsumerMergeCommands commands, ConsumerDataCipher cipher) {
        return new ConsumerMergeProofService(mapper, identities, commands, cipher, java.time.Clock.systemUTC());
    }

    @Bean ConsumerMergeVerificationService consumerMergeVerificationService(ConsumerSmsService sms, WechatIdentityGateway wechat,
        ConsumerSiteResolver sites, ConsumerMergeProofService proofs, ConsumerDataCipher cipher, ConsumerAuthAuditService audit) {
        return new ConsumerMergeVerificationService(sms, wechat, sites, proofs, cipher, audit);
    }

    @Bean ConsumerMergeRequestService consumerMergeRequestService(ConsumerMergeMapper mapper, ConsumerIdentityMapper identities,
        ConsumerMergeCommands commands, ConsumerMergeProofService proofs, ConsumerDataCipher cipher) {
        return new ConsumerMergeRequestService(mapper, identities, commands, proofs, cipher, java.time.Clock.systemUTC());
    }

    @Bean ConsumerDataContributor consumerMergePrivacyContributor(ConsumerMergeMapper mapper, ConsumerMergeAddressMapper addresses,
        ConsumerMergeIdentityMapper identities, ConsumerMergePrivacyMapper lifecycle) {
        return new ConsumerMergePrivacyContributor(mapper, addresses, identities, lifecycle, java.time.Clock.systemUTC());
    }

    @Bean ConsumerMergeExpiryJob consumerMergeExpiryJob(ConsumerMergeMapper mapper, ConsumerMergeRequestService requests) {
        return new ConsumerMergeExpiryJob(mapper, requests, java.time.Clock.systemUTC());
    }

    @Bean ConsumerAuthAuditService consumerAuthAuditService(ConsumerIdentityMapper mapper) {
        return new ConsumerAuthAuditService(mapper);
    }

    @Bean ConsumerAuthenticationService consumerAuthenticationService(ConsumerSiteResolver sites, ConsumerSessions sessions,
        ConsumerIdentityService identities, ConsumerSmsService sms, WechatIdentityGateway wechat, ConsumerAuthAuditService audit) {
        return new ConsumerAuthenticationService(sites, sessions, identities, sms, wechat, audit);
    }

    @Bean ConsumerDataCipher consumerDataCipher(ConsumerProperties properties) {
        if (properties.getSessionSeconds() < 300 || properties.getSessionSeconds() > 86400
            || properties.getSites().isEmpty()) throw new IllegalArgumentException("Invalid consumer session/site configuration");
        properties.getSites().forEach((key, site) -> {
            if (!key.matches("[a-zA-Z0-9_-]{1,64}") || site == null || site.getTenantId() == null
                || !site.getTenantId().matches("[a-zA-Z0-9_-]{1,20}")) {
                throw new IllegalArgumentException("Invalid consumer site mapping");
            }
        });
        return new ConsumerDataCipher(properties.getEncryptionKey(), properties.getIndexKey());
    }

    @Bean ConsumerSiteResolver consumerSiteResolver(ConsumerProperties properties, ConsumerIdentityMapper mapper) {
        return new ConsumerSiteResolver(properties, mapper);
    }

    @Bean ConsumerIdentityService consumerIdentityService(ConsumerIdentityMapper mapper, ConsumerDataCipher cipher) {
        return new ConsumerIdentityService(mapper, cipher);
    }

    /** Read-only contact access for payment/notification channels; disabled with the consumer module. */
    @Bean ConsumerContactLookup consumerContactLookup(ConsumerIdentityMapper mapper, ConsumerDataCipher cipher) {
        return new ConsumerContactLookup(mapper, cipher);
    }

    @Bean ConsumerSessions consumerSessions(ConsumerProperties properties, ConsumerSiteResolver sites,
        ConsumerIdentityService identities, ConsumerIdentityMapper mapper, RedissonClient redis, ConsumerDataCipher cipher) {
        return new ConsumerSessions(properties, sites, identities, mapper, redis, cipher);
    }

    @Bean VerificationCodeStore consumerVerificationCodeStore(RedissonClient redis) {
        return new RedisVerificationCodeStore(redis);
    }

    @Bean
    @ConditionalOnProperty(prefix = "nail.consumer.sms", name = "provider", havingValue = "SMS4J", matchIfMissing = true)
    SmsCodeSender sms4jSmsCodeSender(ConsumerProperties properties) { return new Sms4jCodeSender(properties); }

    /** 本地联调通道：不真实发送短信；生产配置不得设置 nail.consumer.sms.provider=DEV。 */
    @Bean
    @ConditionalOnProperty(prefix = "nail.consumer.sms", name = "provider", havingValue = "DEV")
    SmsCodeSender devSmsCodeSender(ConsumerProperties properties) {
        return new DevSmsCodeSender(properties.getSms().isDevEchoCode());
    }

    @Bean ConsumerSmsService consumerSmsService(VerificationCodeStore store, SmsCodeSender sender, ConsumerDataCipher cipher) {
        return new ConsumerSmsService(store, sender, cipher);
    }

    @Bean WechatIdentityGateway consumerWechatIdentityGateway(ObjectMapper json, ConsumerProperties properties) {
        return new WechatMiniIdentityGateway(json, properties.getWechat().isDevMockEnabled());
    }

    @Bean ConsumerAgreementService consumerAgreementService(ConsumerConsentMapper mapper) {
        return new ConsumerAgreementService(mapper);
    }

    @Bean ConsumerConsentService consumerConsentService(ConsumerConsentMapper mapper, ConsumerIdentityMapper identities,
                                                       ConsumerDataCipher cipher) {
        return new ConsumerConsentService(mapper, identities, cipher);
    }

    @Bean ConsumerMutationService consumerMutationService(ConsumerIdentityMapper identities, ConsumerMutationMapper mapper) {
        return new ConsumerMutationService(identities, mapper);
    }

    /** 订单承诺发货时间对买家的解释文案；只读订单审计，随消费者模块开关。 */
    @Bean ConsumerOrderPromiseService consumerOrderPromiseService(OrderService orders) {
        return new ConsumerOrderPromiseService(orders);
    }

    @Bean ConsumerAddressService consumerAddressService(ConsumerAddressMapper mapper, ConsumerAccessMapper access,
        ConsumerMutationService mutations, ConsumerDataCipher cipher, ObjectMapper json) {
        return new ConsumerAddressService(mapper, access, mutations, cipher, json);
    }

    @Bean ConsumerDataContributor consumerAccountDataContributor(ConsumerIdentityMapper identities, ConsumerPrivacyMapper privacy,
        ConsumerAddressMapper addresses, ConsumerAddressService service, ConsumerDataCipher cipher) {
        return new ConsumerAccountDataContributor(identities, privacy, addresses, service, cipher);
    }

    @Bean HandProfilePrivacyContributor handProfileDataContributor(org.ruoyi.nail.handprofile.HandProfilePrivacyMapper privacy,
        HandProfileMapper mapper,org.ruoyi.nail.handprofile.HandObjectMapper objects,org.ruoyi.nail.handprofile.HandProfileQueries queries) {
        return new HandProfilePrivacyContributor(privacy,mapper,objects,queries);
    }

    @Bean ConsumerPrivacyService consumerPrivacyService(ConsumerPrivacyMapper mapper, ConsumerAccessMapper access,
        ConsumerMutationService mutations, ConsumerDataCipher cipher) {
        return new ConsumerPrivacyService(mapper, access, mutations, cipher);
    }

    @Bean ConsumerPrivacyProcessor consumerPrivacyProcessor(ConsumerPrivacyMapper mapper,
        ConsumerAccessMapper access, ConsumerDataCipher cipher, ObjectMapper json, ConsumerProperties properties,
        java.util.List<ConsumerDataContributor> contributors, ConsumerPrivacyScopeService scopes) {
        return new ConsumerPrivacyProcessor(mapper, access, cipher, json, properties, contributors, scopes);
    }

    @Bean ConsumerPrivacyJob consumerPrivacyJob(ConsumerPrivacyMapper mapper, ConsumerPrivacyProcessor processor) {
        return new ConsumerPrivacyJob(mapper, processor);
    }
}
