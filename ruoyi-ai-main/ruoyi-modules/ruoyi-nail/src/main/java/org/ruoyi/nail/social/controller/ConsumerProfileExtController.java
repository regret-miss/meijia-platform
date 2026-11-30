package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/me/profile")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerProfileExtController {
    private static final String DEFAULT_AVATAR = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=200&auto=format&fit=crop&q=80";

    private final ConsumerSocialMapper mapper;

    @GetMapping
    public R<ProfileView> get(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal) {
        String displayName = mapper.findDisplayName(principal.consumerId());
        var ext = mapper.findProfileExt(principal.consumerId());
        if (ext == null) {
            return R.ok(new ProfileView(
                String.valueOf(principal.consumerId()),
                displayName != null && !displayName.isBlank() && !"新用户".equals(displayName) ? displayName : "小甲",
                DEFAULT_AVATAR,
                "女",
                "",
                "湖南 · 长沙市岳麓区梅溪湖文化艺术街区",
                "热爱指尖美学，探索非遗手工穿戴甲",
                "M码 (16/12/13/12/9mm)",
                "杏仁甲",
                "黄一白"
            ));
        }
        return R.ok(new ProfileView(
            String.valueOf(principal.consumerId()),
            displayName != null && !displayName.isBlank() && !"新用户".equals(displayName) ? displayName : "小甲",
            ext.getAvatarUrl() != null && !ext.getAvatarUrl().isBlank() ? ext.getAvatarUrl() : DEFAULT_AVATAR,
            ext.getGender(),
            ext.getPhone() == null ? "" : ext.getPhone(),
            ext.getAddress() == null || ext.getAddress().isBlank() ? "湖南 · 长沙市岳麓区梅溪湖文化艺术街区" : ext.getAddress(),
            ext.getBio(),
            ext.getNailSize(),
            ext.getPreferredShape(),
            ext.getSkinTone()
        ));
    }

    @PutMapping
    public R<ProfileView> update(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody UpdateProfileRequest body) {
        if (body.nickname() != null && !body.nickname().isBlank()) {
            mapper.updateDisplayName(principal.consumerId(), body.nickname().trim());
        }
        var row = new ConsumerSocialMapper.ProfileExtRow();
        row.setConsumerId(principal.consumerId());
        row.setTenantId(principal.tenantId());
        row.setAvatarUrl(body.avatarUrl() == null ? DEFAULT_AVATAR : body.avatarUrl().trim());
        row.setGender(body.gender() == null || body.gender().isBlank() ? "女" : body.gender().trim());
        row.setPhone(body.phone() == null ? "" : body.phone().trim());
        row.setAddress(body.address() == null ? "" : body.address().trim());
        row.setBio(body.bio() == null ? "" : body.bio().trim());
        row.setNailSize(body.nailSize() == null ? "M码 (16/12/13/12/9mm)" : body.nailSize().trim());
        row.setPreferredShape(body.preferredShape() == null ? "杏仁甲" : body.preferredShape().trim());
        row.setSkinTone(body.skinTone() == null ? "黄一白" : body.skinTone().trim());
        mapper.upsertProfileExt(row);
        return get(principal);
    }

    public record UpdateProfileRequest(
        @Size(max = 80) String nickname,
        @Size(max = 512) String avatarUrl,
        @Size(max = 16) String gender,
        @Size(max = 32) String phone,
        @Size(max = 255) String address,
        @Size(max = 255) String bio,
        @Size(max = 64) String nailSize,
        @Size(max = 32) String preferredShape,
        @Size(max = 32) String skinTone
    ) {}

    public record ProfileView(
        String consumerId,
        String nickname,
        String avatarUrl,
        String gender,
        String phone,
        String address,
        String bio,
        String nailSize,
        String preferredShape,
        String skinTone
    ) {}
}
