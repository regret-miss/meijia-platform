package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.common.tenant.helper.TenantHelper;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/nail/community")
@SaCheckPermission("nail:community:list")
@RequiredArgsConstructor
public class NailCommunityAdminController {
    private static final String DEFAULT_TENANT = "000000";
    private static final String OFFICIAL_AVATAR = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=120&auto=format&fit=crop&q=80";

    private final ConsumerSocialMapper mapper;
    private final ObjectMapper objectMapper;

    private String currentTenant() {
        String t = TenantHelper.getTenantId();
        return (t == null || t.isBlank()) ? DEFAULT_TENANT : t;
    }

    @GetMapping("/stats")
    public R<Map<String, Long>> stats() {
        String tenantId = currentTenant();
        return R.ok(Map.of(
            "totalPosts", mapper.countPosts(tenantId),
            "activePosts", mapper.countActivePosts(tenantId),
            "totalComments", mapper.countComments(tenantId),
            "totalCartItems", mapper.countCartItems(tenantId),
            "totalFavorites", mapper.countFavorites(tenantId),
            "totalHistory", mapper.countHistory(tenantId)
        ));
    }

    @GetMapping("/posts")
    public R<List<AdminPostView>> listPosts(
        @RequestParam(required = false) String category,
        @RequestParam(required = false) String status,
        @RequestParam(required = false) String keyword) {
        String tenantId = currentTenant();
        return R.ok(mapper.adminListPosts(tenantId, category, status, keyword).stream().map(this::toView).toList());
    }

    @PostMapping("/posts")
    public R<AdminPostView> createOfficialPost(@Valid @RequestBody AdminCreatePostRequest body) {
        String tenantId = currentTenant();
        var row = new ConsumerSocialMapper.PostRow();
        row.setTenantId(tenantId);
        row.setConsumerId(0L);
        row.setAuthorName(body.authorName() != null && !body.authorName().isBlank() ? body.authorName().trim() : "LUMI 官方美学官");
        row.setAuthorAvatar(OFFICIAL_AVATAR);
        row.setCategory(body.category() != null && !body.category().isBlank() ? body.category() : "daily");
        row.setPostType(body.postType() != null && !body.postType().isBlank() ? body.postType() : "photo");
        row.setTitle(body.title().trim());
        row.setContent(body.content().trim());
        row.setTopicTag(body.topicTag() != null && !body.topicTag().isBlank() ? body.topicTag().trim() : "#官方精选");
        try {
            row.setImagesJson(objectMapper.writeValueAsString(body.images() == null ? List.of() : body.images()));
        } catch (Exception e) {
            row.setImagesJson("[]");
        }
        row.setLinkedProductId(body.linkedProductId());
        row.setLinkedProductName(body.linkedProductName() == null ? "" : body.linkedProductName());
        row.setLinkedProductPriceCent(body.linkedProductPriceCent() == null ? 0L : body.linkedProductPriceCent());
        row.setLinkedProductThumb(body.linkedProductThumb() == null ? "" : body.linkedProductThumb());
        mapper.insertPost(row);
        row.setStatus("0");
        return R.ok(toView(row));
    }

    @PutMapping("/posts/{postId}/status")
    public R<Void> updateStatus(@PathVariable long postId, @RequestBody StatusRequest body) {
        mapper.adminUpdatePostStatus(currentTenant(), postId, "1".equals(body.status()) ? "1" : "0");
        return R.ok();
    }

    @PutMapping("/posts/{postId}/pin")
    public R<Void> updatePin(@PathVariable long postId, @RequestBody PinRequest body) {
        mapper.adminUpdatePostPin(currentTenant(), postId, body.pinned());
        return R.ok();
    }

    @DeleteMapping("/posts/{postId}")
    public R<Void> deletePost(@PathVariable long postId) {
        String tenantId = currentTenant();
        mapper.adminDeletePostComments(tenantId, postId);
        mapper.adminDeletePost(tenantId, postId);
        return R.ok();
    }

    @GetMapping("/posts/{postId}/comments")
    public R<List<ConsumerSocialMapper.CommentRow>> listComments(@PathVariable long postId) {
        return R.ok(mapper.listComments(currentTenant(), postId));
    }

    @DeleteMapping("/comments/{commentId}")
    public R<Void> deleteComment(@PathVariable long commentId) {
        mapper.adminDeleteComment(currentTenant(), commentId);
        return R.ok();
    }

    private AdminPostView toView(ConsumerSocialMapper.PostRow r) {
        List<String> images = List.of();
        if (r.getImagesJson() != null && !r.getImagesJson().isBlank()) {
            try {
                images = objectMapper.readValue(r.getImagesJson(), new TypeReference<>() {});
            } catch (Exception ignored) {}
        }
        return new AdminPostView(
            String.valueOf(r.getId()), r.getAuthorName(), r.getCategory(), r.getPostType(),
            r.getTitle(), r.getContent(), r.getTopicTag(), images,
            r.getLinkedProductId() == null ? "" : String.valueOf(r.getLinkedProductId()),
            r.getLinkedProductName(), r.getLinkedProductPriceCent() == null ? 0L : r.getLinkedProductPriceCent(),
            r.getLikeCount() == null ? 0 : r.getLikeCount(),
            r.getStarCount() == null ? 0 : r.getStarCount(),
            r.getCommentCount() == null ? 0 : r.getCommentCount(),
            r.getViewCount() == null ? 0 : r.getViewCount(),
            r.getStatus() == null ? "0" : r.getStatus(),
            Boolean.TRUE.equals(r.getPinned()),
            r.getCreateTime() == null ? "" : r.getCreateTime().toString()
        );
    }

    public record StatusRequest(String status) {}
    public record PinRequest(boolean pinned) {}
    public record AdminCreatePostRequest(
        @NotBlank @Size(max = 160) String title,
        @NotBlank @Size(max = 4000) String content,
        String authorName,
        String category,
        String postType,
        String topicTag,
        List<String> images,
        Long linkedProductId,
        String linkedProductName,
        Long linkedProductPriceCent,
        String linkedProductThumb
    ) {}
    public record AdminPostView(
        String id, String authorName, String category, String postType,
        String title, String content, String topicTag, List<String> images,
        String linkedProductId, String linkedProductName, long linkedProductPriceCent,
        int likeCount, int starCount, int commentCount, int viewCount,
        String status, boolean pinned, String createTime
    ) {}
}
