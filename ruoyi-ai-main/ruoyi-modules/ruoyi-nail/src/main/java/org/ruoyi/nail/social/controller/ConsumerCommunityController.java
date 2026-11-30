package org.ruoyi.nail.social.controller;

import cn.dev33.satoken.annotation.SaIgnore;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.ruoyi.common.core.domain.R;
import org.ruoyi.nail.consumer.security.ConsumerPrincipal;
import org.ruoyi.nail.consumer.security.ConsumerWebConfiguration;
import org.ruoyi.nail.social.mapper.ConsumerSocialMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@SaIgnore
@RestController
@RequestMapping("/open/nail/community")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "nail.consumer", name = "enabled", havingValue = "true")
public class ConsumerCommunityController {
    private static final String DEFAULT_TENANT = "000000";
    private static final String DEFAULT_AVATAR = "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=120&auto=format&fit=crop&q=80";

    private final ConsumerSocialMapper mapper;
    private final ObjectMapper objectMapper;

    @GetMapping("/posts")
    public R<List<PostCardView>> listPosts(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal,
        @RequestParam(defaultValue = "all") String category,
        @RequestParam(defaultValue = "30") int limit) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        List<ConsumerSocialMapper.PostRow> rows = mapper.listPosts(tenantId, category, safeLimit);
        return R.ok(rows.stream().map(r -> toCard(r, principal)).toList());
    }

    @GetMapping("/posts/{postId}")
    public R<PostDetailView> postDetail(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal,
        @PathVariable long postId) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        var post = mapper.findPost(tenantId, postId);
        if (post == null) return R.fail("笔记不存在");
        mapper.incrementPostView(postId);
        List<ConsumerSocialMapper.CommentRow> allComments = mapper.listComments(tenantId, postId);
        Map<Long, List<CommentView>> replyMap = new LinkedHashMap<>();
        List<CommentView> roots = new ArrayList<>();
        for (var c : allComments) {
            boolean liked = principal != null && mapper.existsReaction(tenantId, principal.consumerId(), "COMMENT", c.getId(), "LIKE") > 0;
            CommentView view = new CommentView(
                String.valueOf(c.getId()), String.valueOf(c.getParentId()), c.getAuthorName(),
                nonBlank(c.getAuthorAvatar(), DEFAULT_AVATAR), c.getRoleTag(), c.getLocation(),
                Boolean.TRUE.equals(c.getIsAuthor()), c.getLikeCount() == null ? 0 : c.getLikeCount(),
                liked, c.getContent(), c.getCreateTime() == null ? "" : c.getCreateTime().toString(),
                new ArrayList<>()
            );
            if (c.getParentId() == null || c.getParentId() == 0L) {
                roots.add(view);
            } else {
                replyMap.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(view);
            }
        }
        for (var root : roots) {
            List<CommentView> replies = replyMap.get(Long.parseLong(root.id()));
            if (replies != null) root.replies().addAll(replies);
        }
        return R.ok(new PostDetailView(toCard(post, principal), roots));
    }

    @PostMapping("/posts")
    public R<PostCardView> createPost(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @Valid @RequestBody CreatePostRequest body) {
        String displayName = nonBlank(mapper.findDisplayName(principal.consumerId()), "美甲体验官");
        var ext = mapper.findProfileExt(principal.consumerId());
        String avatar = ext != null ? nonBlank(ext.getAvatarUrl(), DEFAULT_AVATAR) : DEFAULT_AVATAR;

        var row = new ConsumerSocialMapper.PostRow();
        row.setTenantId(principal.tenantId());
        row.setConsumerId(principal.consumerId());
        row.setAuthorName(displayName);
        row.setAuthorAvatar(avatar);
        row.setCategory(nonBlank(body.category(), "daily"));
        row.setPostType(nonBlank(body.postType(), "photo"));
        row.setTitle(body.title().trim());
        row.setContent(body.content().trim());
        row.setTopicTag(nonBlank(body.topicTag(), "#穿戴甲日常"));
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
        var saved = mapper.findPost(principal.tenantId(), row.getId());
        return R.ok(toCard(saved != null ? saved : row, principal));
    }

    @PostMapping("/posts/{postId}/react")
    public R<Map<String, Object>> reactPost(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long postId,
        @Valid @RequestBody ReactRequest body) {
        String type = body.reactionType().toUpperCase(Locale.ROOT);
        if (!Set.of("LIKE", "STAR").contains(type)) return R.fail("不支持的互动类型");
        boolean exists = mapper.existsReaction(principal.tenantId(), principal.consumerId(), "POST", postId, type) > 0;
        boolean active;
        if (exists) {
            mapper.deleteReaction(principal.tenantId(), principal.consumerId(), "POST", postId, type);
            if ("LIKE".equals(type)) mapper.adjustPostLike(postId, -1);
            else mapper.adjustPostStar(postId, -1);
            active = false;
        } else {
            mapper.insertReaction(principal.tenantId(), principal.consumerId(), "POST", postId, type);
            if ("LIKE".equals(type)) mapper.adjustPostLike(postId, 1);
            else mapper.adjustPostStar(postId, 1);
            active = true;
        }
        var post = mapper.findPost(principal.tenantId(), postId);
        return R.ok(Map.of(
            "active", active,
            "likeCount", post == null || post.getLikeCount() == null ? 0 : post.getLikeCount(),
            "starCount", post == null || post.getStarCount() == null ? 0 : post.getStarCount()
        ));
    }

    @PostMapping("/posts/{postId}/follow")
    public R<Map<String, Object>> toggleFollowAuthor(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long postId) {
        var post = mapper.findPost(principal.tenantId(), postId);
        if (post == null) return R.fail("笔记不存在");
        long authorKey = resolveAuthorKey(post);
        boolean exists = mapper.existsReaction(principal.tenantId(), principal.consumerId(), "AUTHOR", authorKey, "FOLLOW") > 0;
        if (exists) {
            mapper.deleteReaction(principal.tenantId(), principal.consumerId(), "AUTHOR", authorKey, "FOLLOW");
            return R.ok(Map.of("followed", false));
        }
        mapper.insertReaction(principal.tenantId(), principal.consumerId(), "AUTHOR", authorKey, "FOLLOW");
        return R.ok(Map.of("followed", true));
    }

    @PostMapping("/posts/{postId}/comments")
    public R<CommentView> addComment(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long postId,
        @Valid @RequestBody CreateCommentRequest body) {
        var post = mapper.findPost(principal.tenantId(), postId);
        if (post == null) return R.fail("笔记不存在");
        String displayName = nonBlank(mapper.findDisplayName(principal.consumerId()), "美甲体验官");
        var ext = mapper.findProfileExt(principal.consumerId());
        String avatar = ext != null ? nonBlank(ext.getAvatarUrl(), DEFAULT_AVATAR) : DEFAULT_AVATAR;
        String defaultTag = ext != null ? (nonBlank(ext.getSkinTone(), "黄一白") + " · " + nonBlank(ext.getPreferredShape(), "杏仁甲")) : "黄一白 · M码";

        var row = new ConsumerSocialMapper.CommentRow();
        row.setTenantId(principal.tenantId());
        row.setPostId(postId);
        row.setParentId(body.parentId() == null ? 0L : body.parentId());
        row.setConsumerId(principal.consumerId());
        row.setAuthorName(displayName);
        row.setAuthorAvatar(avatar);
        row.setRoleTag(nonBlank(body.roleTag(), defaultTag));
        row.setLocation(nonBlank(body.location(), "湖南"));
        row.setIsAuthor(Objects.equals(post.getConsumerId(), principal.consumerId()));
        row.setContent(body.content().trim());
        mapper.insertComment(row);
        mapper.incrementPostComment(postId);
        return R.ok(new CommentView(
            String.valueOf(row.getId()), String.valueOf(row.getParentId()), row.getAuthorName(),
            row.getAuthorAvatar(), row.getRoleTag(), row.getLocation(), Boolean.TRUE.equals(row.getIsAuthor()),
            0, false, row.getContent(), "刚刚", List.of()
        ));
    }

    @PostMapping("/comments/{commentId}/like")
    public R<Map<String, Object>> likeComment(
        @RequestAttribute(ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE) ConsumerPrincipal principal,
        @PathVariable long commentId) {
        boolean exists = mapper.existsReaction(principal.tenantId(), principal.consumerId(), "COMMENT", commentId, "LIKE") > 0;
        if (exists) {
            mapper.deleteReaction(principal.tenantId(), principal.consumerId(), "COMMENT", commentId, "LIKE");
            mapper.adjustCommentLike(commentId, -1);
            return R.ok(Map.of("liked", false));
        }
        mapper.insertReaction(principal.tenantId(), principal.consumerId(), "COMMENT", commentId, "LIKE");
        mapper.adjustCommentLike(commentId, 1);
        return R.ok(Map.of("liked", true));
    }

    @GetMapping("/topics")
    public R<List<TopicView>> hotTopics(
        @RequestAttribute(value = ConsumerWebConfiguration.PRINCIPAL_ATTRIBUTE, required = false) ConsumerPrincipal principal) {
        String tenantId = principal != null ? principal.tenantId() : DEFAULT_TENANT;
        List<ConsumerSocialMapper.TopicRow> rows = mapper.listHotTopics(tenantId);
        List<TopicView> result = new ArrayList<>();
        int rank = 1;
        for (var r : rows) {
            result.add(new TopicView(rank++, r.getTopicTag(), r.getPostCount(), r.getTotalViews() == null ? 0L : r.getTotalViews(),
                r.getLinkedProductId() == null ? "" : String.valueOf(r.getLinkedProductId()),
                nonBlank(r.getThumb(), "https://images.unsplash.com/photo-1604654894610-df63bc536371?w=300&auto=format&fit=crop&q=80")));
        }
        return R.ok(result);
    }

    private static long resolveAuthorKey(ConsumerSocialMapper.PostRow r) {
        return (r.getConsumerId() != null && r.getConsumerId() > 0L) ? r.getConsumerId() : -r.getId();
    }

    private PostCardView toCard(ConsumerSocialMapper.PostRow r, ConsumerPrincipal principal) {
        List<String> images = List.of();
        if (r.getImagesJson() != null && !r.getImagesJson().isBlank()) {
            try {
                images = objectMapper.readValue(r.getImagesJson(), new TypeReference<>() {});
            } catch (Exception ignored) {}
        }
        long authorKey = resolveAuthorKey(r);
        boolean liked = principal != null && mapper.existsReaction(r.getTenantId(), principal.consumerId(), "POST", r.getId(), "LIKE") > 0;
        boolean starred = principal != null && mapper.existsReaction(r.getTenantId(), principal.consumerId(), "POST", r.getId(), "STAR") > 0;
        boolean followed = principal != null && mapper.existsReaction(r.getTenantId(), principal.consumerId(), "AUTHOR", authorKey, "FOLLOW") > 0;
        return new PostCardView(
            String.valueOf(r.getId()), String.valueOf(authorKey), r.getAuthorName(), nonBlank(r.getAuthorAvatar(), DEFAULT_AVATAR),
            r.getCategory(), r.getPostType(), r.getTitle(), r.getContent(), r.getTopicTag(), images,
            r.getLinkedProductId() == null ? "" : String.valueOf(r.getLinkedProductId()),
            r.getLinkedProductName(), r.getLinkedProductPriceCent() == null ? 0L : r.getLinkedProductPriceCent(),
            r.getLinkedProductThumb(), r.getLikeCount() == null ? 0 : r.getLikeCount(),
            r.getStarCount() == null ? 0 : r.getStarCount(), r.getCommentCount() == null ? 0 : r.getCommentCount(),
            r.getViewCount() == null ? 0 : r.getViewCount(), liked, starred, followed,
            r.getCreateTime() == null ? "" : r.getCreateTime().toString()
        );
    }

    private static String nonBlank(String s, String fallback) {
        return s != null && !s.isBlank() ? s : fallback;
    }

    public record CreatePostRequest(
        @NotBlank @Size(max = 160) String title,
        @NotBlank @Size(max = 4000) String content,
        String category,
        String postType,
        String topicTag,
        List<String> images,
        Long linkedProductId,
        String linkedProductName,
        Long linkedProductPriceCent,
        String linkedProductThumb
    ) {}
    public record ReactRequest(@NotBlank String reactionType) {}
    public record CreateCommentRequest(Long parentId, @NotBlank @Size(max = 1000) String content, String roleTag, String location) {}
    public record PostCardView(
        String id, String authorId, String authorName, String authorAvatar, String category, String postType,
        String title, String content, String topicTag, List<String> images,
        String linkedProductId, String linkedProductName, long linkedProductPriceCent, String linkedProductThumb,
        int likeCount, int starCount, int commentCount, int viewCount, boolean liked, boolean starred, boolean followed, String createTime
    ) {}
    public record CommentView(
        String id, String parentId, String authorName, String authorAvatar, String roleTag,
        String location, boolean isAuthor, int likeCount, boolean liked, String content,
        String createTime, List<CommentView> replies
    ) {}
    public record PostDetailView(PostCardView post, List<CommentView> comments) {}
    public record TopicView(int rank, String topicTag, int postCount, long totalViews, String linkedProductId, String thumb) {}
}
