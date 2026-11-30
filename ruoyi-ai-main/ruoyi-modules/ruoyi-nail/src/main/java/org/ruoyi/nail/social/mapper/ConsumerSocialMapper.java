package org.ruoyi.nail.social.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import lombok.Data;
import org.apache.ibatis.annotations.*;

import java.time.LocalDateTime;
import java.util.List;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface ConsumerSocialMapper {

    // ===== Profile Extension =====
    @Select("SELECT display_name FROM nail_consumer WHERE id = #{consumerId}")
    String findDisplayName(@Param("consumerId") long consumerId);

    @Update("UPDATE nail_consumer SET display_name = #{displayName} WHERE id = #{consumerId}")
    int updateDisplayName(@Param("consumerId") long consumerId, @Param("displayName") String displayName);

    @Select("""
        SELECT consumer_id AS consumerId, tenant_id AS tenantId, avatar_url AS avatarUrl,
               gender, phone, address, bio, nail_size AS nailSize, preferred_shape AS preferredShape, skin_tone AS skinTone,
               auth_status AS authStatus, auth_channel AS authChannel, openid_masked AS openidMasked,
               authorized_at AS authorizedAt, last_login_at AS lastLoginAt, login_count AS loginCount,
               last_login_ip AS lastLoginIp, device_info AS deviceInfo, agreed_terms_version AS agreedTermsVersion
        FROM nail_consumer_profile_ext WHERE consumer_id = #{consumerId}
        """)
    ProfileExtRow findProfileExt(@Param("consumerId") long consumerId);

    @Insert("""
        INSERT INTO nail_consumer_profile_ext
        (consumer_id, tenant_id, avatar_url, gender, phone, address, bio, nail_size, preferred_shape, skin_tone,
         auth_status, auth_channel, openid_masked, authorized_at, last_login_at, login_count, last_login_ip, device_info, agreed_terms_version)
        VALUES
        (#{consumerId}, #{tenantId}, #{avatarUrl}, '女', #{phone}, '', '', 'M码 (16/12/13/12/9mm)', '杏仁甲', '黄一白',
         #{authStatus}, #{authChannel}, #{openidMasked}, NOW(3), NOW(3), 1, #{lastLoginIp}, #{deviceInfo}, #{agreedTermsVersion})
        ON DUPLICATE KEY UPDATE
          tenant_id = VALUES(tenant_id),
          avatar_url = IF(VALUES(avatar_url) <> '', VALUES(avatar_url), avatar_url),
          phone = IF(VALUES(phone) <> '', VALUES(phone), phone),
          auth_status = VALUES(auth_status),
          auth_channel = VALUES(auth_channel),
          openid_masked = IF(VALUES(openid_masked) <> '', VALUES(openid_masked), openid_masked),
          authorized_at = COALESCE(authorized_at, NOW(3)),
          last_login_at = NOW(3),
          login_count = COALESCE(login_count, 0) + 1,
          last_login_ip = VALUES(last_login_ip),
          device_info = IF(VALUES(device_info) <> '', VALUES(device_info), device_info),
          agreed_terms_version = IF(VALUES(agreed_terms_version) <> '', VALUES(agreed_terms_version), agreed_terms_version)
        """)
    int recordWechatAuthorization(@Param("consumerId") long consumerId, @Param("tenantId") String tenantId,
                                  @Param("avatarUrl") String avatarUrl, @Param("phone") String phone,
                                  @Param("authStatus") String authStatus, @Param("authChannel") String authChannel,
                                  @Param("openidMasked") String openidMasked, @Param("lastLoginIp") String lastLoginIp,
                                  @Param("deviceInfo") String deviceInfo, @Param("agreedTermsVersion") String agreedTermsVersion);

    @Insert("""
        INSERT INTO nail_consumer_profile_ext (consumer_id, tenant_id, phone)
        VALUES (#{consumerId}, #{tenantId}, #{phone})
        ON DUPLICATE KEY UPDATE phone = VALUES(phone)
        """)
    int updateProfilePhone(@Param("consumerId") long consumerId, @Param("tenantId") String tenantId, @Param("phone") String phone);

    @Insert("""
        INSERT INTO nail_consumer_profile_ext
        (consumer_id, tenant_id, avatar_url, gender, phone, address, bio, nail_size, preferred_shape, skin_tone)
        VALUES (#{consumerId}, #{tenantId}, #{avatarUrl}, #{gender}, #{phone}, #{address}, #{bio}, #{nailSize}, #{preferredShape}, #{skinTone})
        ON DUPLICATE KEY UPDATE
          avatar_url = VALUES(avatar_url), gender = VALUES(gender), phone = VALUES(phone), address = VALUES(address),
          bio = VALUES(bio), nail_size = VALUES(nail_size), preferred_shape = VALUES(preferred_shape), skin_tone = VALUES(skin_tone)
        """)
    int upsertProfileExt(ProfileExtRow row);

    // ===== Cart =====
    @Select("""
        SELECT id, product_id AS productId, sku_id AS skuId, product_name AS productName,
               sku_name AS skuName, price_cent AS priceCent, image_url AS imageUrl, qty, checked
        FROM nail_consumer_cart_item
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        ORDER BY update_time DESC, id DESC
        """)
    List<CartItemRow> listCart(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Insert("""
        INSERT INTO nail_consumer_cart_item
        (tenant_id, consumer_id, product_id, sku_id, product_name, sku_name, price_cent, image_url, qty, checked)
        VALUES (#{tenantId}, #{consumerId}, #{productId}, #{skuId}, #{productName}, #{skuName}, #{priceCent}, #{imageUrl}, #{qty}, 1)
        ON DUPLICATE KEY UPDATE
          qty = qty + VALUES(qty), price_cent = VALUES(price_cent),
          product_name = VALUES(product_name), sku_name = VALUES(sku_name),
          image_url = IF(VALUES(image_url) <> '', VALUES(image_url), image_url), checked = 1
        """)
    int addCartItem(CartItemRow row);

    @Update("""
        UPDATE nail_consumer_cart_item
        SET qty = #{qty}, checked = #{checked}
        WHERE id = #{id} AND tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        """)
    int updateCartItem(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("id") long id, @Param("qty") int qty, @Param("checked") boolean checked);

    @Update("""
        UPDATE nail_consumer_cart_item SET checked = #{checked}
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        """)
    int checkAllCart(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId, @Param("checked") boolean checked);

    @Delete("DELETE FROM nail_consumer_cart_item WHERE id = #{id} AND tenant_id = #{tenantId} AND consumer_id = #{consumerId}")
    int deleteCartItem(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId, @Param("id") long id);

    @Delete("DELETE FROM nail_consumer_cart_item WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}")
    int clearCart(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Delete("DELETE FROM nail_consumer_cart_item WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND checked = 1")
    int deleteCheckedCartItems(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Insert("""
        INSERT INTO nail_order
        (id, tenant_id, consumer_id, order_no, short_no, order_status, payment_status, fulfillment_status, after_sale_status,
         item_amount, fee_amount, shipping_amount, total_amount, currency, price_snapshot, address_snapshot, version, create_request_id)
        VALUES
        (#{id}, #{tenantId}, #{consumerId}, #{orderNo}, #{shortNo}, #{orderStatus}, #{paymentStatus}, 'UNASSIGNED', 'NONE',
         #{itemAmount}, 0, 0, #{totalAmount}, 'CNY', #{priceSnapshot}, #{addressSnapshot}, 0, #{createRequestId})
        """)
    int insertRetailOrder(@Param("id") long id, @Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                          @Param("orderNo") String orderNo, @Param("shortNo") String shortNo,
                          @Param("orderStatus") String orderStatus, @Param("paymentStatus") String paymentStatus,
                          @Param("itemAmount") long itemAmount, @Param("totalAmount") long totalAmount,
                          @Param("priceSnapshot") String priceSnapshot, @Param("addressSnapshot") String addressSnapshot,
                          @Param("createRequestId") String createRequestId);

    @Insert("""
        INSERT INTO nail_order_item
        (id, tenant_id, order_id, sku_id, product_id, name, unit_amount, quantity, amount)
        VALUES
        (#{id}, #{tenantId}, #{orderId}, #{skuId}, #{productId}, #{name}, #{unitAmount}, #{quantity}, #{amount})
        """)
    int insertRetailOrderItem(@Param("id") long id, @Param("tenantId") String tenantId, @Param("orderId") long orderId,
                              @Param("skuId") long skuId, @Param("productId") long productId, @Param("name") String name,
                              @Param("unitAmount") long unitAmount, @Param("quantity") int quantity, @Param("amount") long amount);

    @Select("SELECT price_cent FROM nail_product_sku WHERE tenant_id = #{tenantId} AND id = #{skuId} AND status = '0' AND del_flag = '0'")
    Long findActiveSkuPriceCent(@Param("tenantId") String tenantId, @Param("skuId") long skuId);

    @Update("""
        UPDATE nail_product_sku
        SET stock_quantity = stock_quantity - #{qty}, update_time = NOW()
        WHERE tenant_id = #{tenantId} AND id = #{skuId} AND status = '0' AND del_flag = '0' AND stock_quantity >= #{qty}
        """)
    int decrementSkuStock(@Param("tenantId") String tenantId, @Param("skuId") long skuId, @Param("qty") int qty);

    // ===== Favorites =====
    @Select("""
        SELECT id, target_type AS targetType, target_id AS targetId, title, subtitle,
               cover_url AS coverUrl, price_cent AS priceCent, create_time AS createTime
        FROM nail_consumer_favorite
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND (#{targetType} IS NULL OR #{targetType} = '' OR target_type = #{targetType})
        ORDER BY create_time DESC, id DESC LIMIT 100
        """)
    List<FavoriteRow> listFavorites(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                                    @Param("targetType") String targetType);

    @Select("""
        SELECT COUNT(1) FROM nail_consumer_favorite
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND target_type = #{targetType} AND target_id = #{targetId}
        """)
    int existsFavorite(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("targetType") String targetType, @Param("targetId") long targetId);

    @Insert("""
        INSERT IGNORE INTO nail_consumer_favorite
        (tenant_id, consumer_id, target_type, target_id, title, subtitle, cover_url, price_cent)
        VALUES (#{tenantId}, #{consumerId}, #{targetType}, #{targetId}, #{title}, #{subtitle}, #{coverUrl}, #{priceCent})
        """)
    int insertFavorite(FavoriteRow row);

    @Delete("""
        DELETE FROM nail_consumer_favorite
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND target_type = #{targetType} AND target_id = #{targetId}
        """)
    int deleteFavorite(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("targetType") String targetType, @Param("targetId") long targetId);

    // ===== Browse / Try-on History =====
    @Select("""
        SELECT id, history_type AS historyType, product_id AS productId, title,
               cover_url AS coverUrl, price_cent AS priceCent, shape_label AS shapeLabel,
               COALESCE(view_count, 1) AS viewCount, last_viewed_at AS lastViewedAt
        FROM nail_consumer_browse_history
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND (#{historyType} IS NULL OR #{historyType} = '' OR history_type = #{historyType})
        ORDER BY last_viewed_at DESC, id DESC LIMIT 50
        """)
    List<HistoryRow> listHistory(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                                 @Param("historyType") String historyType);

    @Insert("""
        INSERT INTO nail_consumer_browse_history
        (tenant_id, consumer_id, history_type, product_id, title, cover_url, price_cent, shape_label, view_count, last_viewed_at)
        VALUES (#{tenantId}, #{consumerId}, #{historyType}, #{productId}, #{title}, #{coverUrl}, #{priceCent}, #{shapeLabel}, 1, NOW(3))
        ON DUPLICATE KEY UPDATE
          title = VALUES(title), cover_url = VALUES(cover_url), price_cent = VALUES(price_cent),
          shape_label = VALUES(shape_label), view_count = COALESCE(view_count, 1) + 1, last_viewed_at = NOW(3)
        """)
    int upsertHistory(HistoryRow row);

    @Delete("DELETE FROM nail_consumer_browse_history WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}")
    int clearHistory(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    // ===== Community Posts =====
    @Select("""
        SELECT id, tenant_id AS tenantId, consumer_id AS consumerId, author_name AS authorName,
               author_avatar AS authorAvatar, category, post_type AS postType, title, content,
               topic_tag AS topicTag, images_json AS imagesJson, linked_product_id AS linkedProductId,
               linked_product_name AS linkedProductName, linked_product_price_cent AS linkedProductPriceCent,
               linked_product_thumb AS linkedProductThumb, like_count AS likeCount, star_count AS starCount,
               comment_count AS commentCount, view_count AS viewCount, status, pinned, create_time AS createTime
        FROM nail_community_post
        WHERE tenant_id = #{tenantId} AND status = '0'
          AND (#{category} IS NULL OR #{category} = '' OR #{category} = 'all' OR category = #{category})
        ORDER BY pinned DESC, create_time DESC, id DESC LIMIT #{limit}
        """)
    List<PostRow> listPosts(@Param("tenantId") String tenantId, @Param("category") String category, @Param("limit") int limit);

    @Select("""
        SELECT id, tenant_id AS tenantId, consumer_id AS consumerId, author_name AS authorName,
               author_avatar AS authorAvatar, category, post_type AS postType, title, content,
               topic_tag AS topicTag, images_json AS imagesJson, linked_product_id AS linkedProductId,
               linked_product_name AS linkedProductName, linked_product_price_cent AS linkedProductPriceCent,
               linked_product_thumb AS linkedProductThumb, like_count AS likeCount, star_count AS starCount,
               comment_count AS commentCount, view_count AS viewCount, status, pinned, create_time AS createTime
        FROM nail_community_post
        WHERE tenant_id = #{tenantId} AND id = #{postId} AND status = '0'
        """)
    PostRow findPost(@Param("tenantId") String tenantId, @Param("postId") long postId);

    @Insert("""
        INSERT INTO nail_community_post
        (tenant_id, consumer_id, author_name, author_avatar, category, post_type, title, content, topic_tag,
         images_json, linked_product_id, linked_product_name, linked_product_price_cent, linked_product_thumb, status)
        VALUES (#{tenantId}, #{consumerId}, #{authorName}, #{authorAvatar}, #{category}, #{postType}, #{title}, #{content}, #{topicTag},
         #{imagesJson}, #{linkedProductId}, #{linkedProductName}, #{linkedProductPriceCent}, #{linkedProductThumb}, '0')
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertPost(PostRow row);

    @Update("UPDATE nail_community_post SET view_count = view_count + 1 WHERE id = #{postId}")
    int incrementPostView(@Param("postId") long postId);

    @Update("UPDATE nail_community_post SET like_count = GREATEST(0, like_count + #{delta}) WHERE id = #{postId}")
    int adjustPostLike(@Param("postId") long postId, @Param("delta") int delta);

    @Update("UPDATE nail_community_post SET star_count = GREATEST(0, star_count + #{delta}) WHERE id = #{postId}")
    int adjustPostStar(@Param("postId") long postId, @Param("delta") int delta);

    @Update("UPDATE nail_community_post SET comment_count = comment_count + 1 WHERE id = #{postId}")
    int incrementPostComment(@Param("postId") long postId);

    // ===== Community Comments & Reactions =====
    @Select("""
        SELECT id, post_id AS postId, parent_id AS parentId, consumer_id AS consumerId,
               author_name AS authorName, author_avatar AS authorAvatar, role_tag AS roleTag,
               location, is_author AS isAuthor, like_count AS likeCount, content, create_time AS createTime
        FROM nail_community_comment
        WHERE tenant_id = #{tenantId} AND post_id = #{postId}
        ORDER BY create_time ASC, id ASC
        """)
    List<CommentRow> listComments(@Param("tenantId") String tenantId, @Param("postId") long postId);

    @Insert("""
        INSERT INTO nail_community_comment
        (tenant_id, post_id, parent_id, consumer_id, author_name, author_avatar, role_tag, location, is_author, content)
        VALUES (#{tenantId}, #{postId}, #{parentId}, #{consumerId}, #{authorName}, #{authorAvatar}, #{roleTag}, #{location}, #{isAuthor}, #{content})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertComment(CommentRow row);

    @Update("UPDATE nail_community_comment SET like_count = GREATEST(0, like_count + #{delta}) WHERE id = #{commentId}")
    int adjustCommentLike(@Param("commentId") long commentId, @Param("delta") int delta);

    @Select("""
        SELECT COUNT(1) FROM nail_community_reaction
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND target_type = #{targetType} AND target_id = #{targetId} AND reaction_type = #{reactionType}
        """)
    int existsReaction(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("targetType") String targetType, @Param("targetId") long targetId,
                       @Param("reactionType") String reactionType);

    @Insert("""
        INSERT IGNORE INTO nail_community_reaction
        (tenant_id, consumer_id, target_type, target_id, reaction_type)
        VALUES (#{tenantId}, #{consumerId}, #{targetType}, #{targetId}, #{reactionType})
        """)
    int insertReaction(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("targetType") String targetType, @Param("targetId") long targetId,
                       @Param("reactionType") String reactionType);

    @Delete("""
        DELETE FROM nail_community_reaction
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND target_type = #{targetType} AND target_id = #{targetId} AND reaction_type = #{reactionType}
        """)
    int deleteReaction(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                       @Param("targetType") String targetType, @Param("targetId") long targetId,
                       @Param("reactionType") String reactionType);

    @Select("""
        SELECT topic_tag AS topicTag, COUNT(1) AS postCount, SUM(view_count) AS totalViews,
               MAX(linked_product_id) AS linkedProductId, MAX(linked_product_thumb) AS thumb
        FROM nail_community_post
        WHERE tenant_id = #{tenantId} AND status = '0' AND topic_tag <> ''
        GROUP BY topic_tag
        ORDER BY totalViews DESC LIMIT 8
        """)
    List<TopicRow> listHotTopics(@Param("tenantId") String tenantId);

    // ===== Admin Community Management =====
    @Select("""
        SELECT id, tenant_id AS tenantId, consumer_id AS consumerId, author_name AS authorName,
               author_avatar AS authorAvatar, category, post_type AS postType, title, content,
               topic_tag AS topicTag, images_json AS imagesJson, linked_product_id AS linkedProductId,
               linked_product_name AS linkedProductName, linked_product_price_cent AS linkedProductPriceCent,
               linked_product_thumb AS linkedProductThumb, like_count AS likeCount, star_count AS starCount,
               comment_count AS commentCount, view_count AS viewCount, status, pinned, create_time AS createTime
        FROM nail_community_post
        WHERE tenant_id = #{tenantId}
          AND (#{category} IS NULL OR #{category} = '' OR #{category} = 'all' OR category = #{category})
          AND (#{status} IS NULL OR #{status} = '' OR status = #{status})
          AND (#{keyword} IS NULL OR #{keyword} = '' OR title LIKE CONCAT('%', #{keyword}, '%') OR author_name LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY pinned DESC, create_time DESC, id DESC LIMIT 100
        """)
    List<PostRow> adminListPosts(@Param("tenantId") String tenantId, @Param("category") String category,
                                 @Param("status") String status, @Param("keyword") String keyword);

    @Update("UPDATE nail_community_post SET pinned = #{pinned} WHERE id = #{postId} AND tenant_id = #{tenantId}")
    int adminUpdatePostPin(@Param("tenantId") String tenantId, @Param("postId") long postId, @Param("pinned") boolean pinned);

    @Update("UPDATE nail_community_post SET status = #{status} WHERE id = #{postId} AND tenant_id = #{tenantId}")
    int adminUpdatePostStatus(@Param("tenantId") String tenantId, @Param("postId") long postId, @Param("status") String status);

    @Delete("DELETE FROM nail_community_post WHERE id = #{postId} AND tenant_id = #{tenantId}")
    int adminDeletePost(@Param("tenantId") String tenantId, @Param("postId") long postId);

    @Delete("DELETE FROM nail_community_comment WHERE post_id = #{postId} AND tenant_id = #{tenantId}")
    int adminDeletePostComments(@Param("tenantId") String tenantId, @Param("postId") long postId);

    @Delete("DELETE FROM nail_community_comment WHERE id = #{commentId} AND tenant_id = #{tenantId}")
    int adminDeleteComment(@Param("tenantId") String tenantId, @Param("commentId") long commentId);

    @Select("SELECT COUNT(1) FROM nail_community_post WHERE tenant_id = #{tenantId}")
    long countPosts(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_community_post WHERE tenant_id = #{tenantId} AND status = '0'")
    long countActivePosts(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_community_comment WHERE tenant_id = #{tenantId}")
    long countComments(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_consumer_cart_item WHERE tenant_id = #{tenantId}")
    long countCartItems(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_consumer_favorite WHERE tenant_id = #{tenantId}")
    long countFavorites(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_consumer_browse_history WHERE tenant_id = #{tenantId}")
    long countHistory(@Param("tenantId") String tenantId);

    // ===== MiniProgram Admin Lists =====
    @Select("""
        SELECT c.id, c.consumer_id AS consumerId, COALESCE(u.display_name, CONCAT('用户#', c.consumer_id)) AS consumerName,
               c.product_id AS productId, c.sku_id AS skuId, c.product_name AS productName,
               c.sku_name AS skuName, c.price_cent AS priceCent, c.image_url AS imageUrl,
               c.qty, c.checked, c.update_time AS updateTime
        FROM nail_consumer_cart_item c
        LEFT JOIN nail_consumer u ON u.id = c.consumer_id
        WHERE c.tenant_id = #{tenantId}
          AND (#{keyword} IS NULL OR #{keyword} = '' OR c.product_name LIKE CONCAT('%', #{keyword}, '%') OR u.display_name LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY c.update_time DESC, c.id DESC LIMIT 100
        """)
    List<AdminCartRow> adminListCarts(@Param("tenantId") String tenantId, @Param("keyword") String keyword);

    @Delete("DELETE FROM nail_consumer_cart_item WHERE id = #{id} AND tenant_id = #{tenantId}")
    int adminDeleteCart(@Param("tenantId") String tenantId, @Param("id") long id);

    @Select("""
        SELECT f.id, f.consumer_id AS consumerId, COALESCE(u.display_name, CONCAT('用户#', f.consumer_id)) AS consumerName,
               f.target_type AS targetType, f.target_id AS targetId, f.title, f.subtitle,
               f.cover_url AS coverUrl, f.price_cent AS priceCent, f.create_time AS createTime
        FROM nail_consumer_favorite f
        LEFT JOIN nail_consumer u ON u.id = f.consumer_id
        WHERE f.tenant_id = #{tenantId}
          AND (#{keyword} IS NULL OR #{keyword} = '' OR f.title LIKE CONCAT('%', #{keyword}, '%') OR u.display_name LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY f.create_time DESC, f.id DESC LIMIT 100
        """)
    List<AdminFavoriteRow> adminListFavorites(@Param("tenantId") String tenantId, @Param("keyword") String keyword);

    @Delete("DELETE FROM nail_consumer_favorite WHERE id = #{id} AND tenant_id = #{tenantId}")
    int adminDeleteFavorite(@Param("tenantId") String tenantId, @Param("id") long id);

    @Select("""
        SELECT h.id, h.consumer_id AS consumerId, COALESCE(u.display_name, CONCAT('用户#', h.consumer_id)) AS consumerName,
               h.history_type AS historyType, h.product_id AS productId, h.title, h.cover_url AS coverUrl,
               h.price_cent AS priceCent, h.shape_label AS shapeLabel, h.last_viewed_at AS lastViewedAt
        FROM nail_consumer_browse_history h
        LEFT JOIN nail_consumer u ON u.id = h.consumer_id
        WHERE h.tenant_id = #{tenantId}
          AND (#{keyword} IS NULL OR #{keyword} = '' OR h.title LIKE CONCAT('%', #{keyword}, '%') OR u.display_name LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY h.last_viewed_at DESC, h.id DESC LIMIT 100
        """)
    List<AdminHistoryRow> adminListHistory(@Param("tenantId") String tenantId, @Param("keyword") String keyword);

    @Select("""
        SELECT u.id AS consumerId, u.display_name AS nickname, u.status, u.create_time AS createTime,
               COALESCE(e.avatar_url, '') AS avatarUrl, COALESCE(e.gender, '女') AS gender,
               COALESCE(e.phone, '') AS phone,
               COALESCE(e.bio, '') AS bio, COALESCE(e.nail_size, '') AS nailSize,
               COALESCE(e.preferred_shape, '') AS preferredShape, COALESCE(e.skin_tone, '') AS skinTone,
               COALESCE(e.auth_status, 'GUEST') AS authStatus,
               COALESCE(e.auth_channel, '') AS authChannel,
               COALESCE(e.openid_masked, '') AS openidMasked,
               e.authorized_at AS authorizedAt,
               COALESCE(e.last_login_at, (SELECT MAX(l.create_time) FROM nail_consumer_login_log l WHERE l.consumer_id = u.id AND l.outcome_code = 'SUCCESS')) AS lastLoginAt,
               COALESCE(NULLIF(e.login_count, 0), (SELECT COUNT(1) FROM nail_consumer_login_log l WHERE l.consumer_id = u.id AND l.action IN ('LOGIN', 'SESSION_LOGIN') AND l.outcome_code = 'SUCCESS')) AS loginCount,
               COALESCE(e.last_login_ip, '') AS lastLoginIp,
               COALESCE(e.device_info, '') AS deviceInfo,
               COALESCE(e.agreed_terms_version, '') AS agreedTermsVersion,
               COALESCE((SELECT GROUP_CONCAT(DISTINCT i.identity_type ORDER BY i.identity_type SEPARATOR ',') FROM nail_consumer_identity i WHERE i.consumer_id = u.id), '') AS identityTypes
        FROM nail_consumer u
        LEFT JOIN nail_consumer_profile_ext e ON e.consumer_id = u.id
        WHERE (#{keyword} IS NULL OR #{keyword} = ''
               OR u.display_name LIKE CONCAT('%', #{keyword}, '%')
               OR CAST(u.id AS CHAR) LIKE CONCAT('%', #{keyword}, '%')
               OR COALESCE(e.phone, '') LIKE CONCAT('%', #{keyword}, '%')
               OR COALESCE(e.openid_masked, '') LIKE CONCAT('%', #{keyword}, '%'))
          AND (#{authStatus} IS NULL OR #{authStatus} = '' OR COALESCE(e.auth_status, 'GUEST') = #{authStatus})
        ORDER BY COALESCE(e.last_login_at, u.update_time, u.create_time) DESC, u.id DESC LIMIT 100
        """)
    List<AdminUserRow> adminListUsers(@Param("keyword") String keyword, @Param("authStatus") String authStatus);

    @Select("SELECT COUNT(1) FROM nail_consumer")
    long countConsumers();

    @Select("SELECT COUNT(1) FROM nail_consumer_profile_ext WHERE auth_status = 'WECHAT_AUTHORIZED'")
    long countWechatAuthorizedUsers();

    @Select("""
        SELECT COUNT(1) FROM nail_consumer_login_log
        WHERE (tenant_id = #{tenantId} OR tenant_id IS NULL)
          AND action IN ('LOGIN', 'SESSION_LOGIN', 'WECHAT_AUTHORIZE')
          AND outcome_code = 'SUCCESS'
          AND create_time >= CURDATE()
        """)
    long countTodayLoginLogs(@Param("tenantId") String tenantId);

    @Select("""
        SELECT COUNT(1) FROM nail_consumer_login_log
        WHERE (tenant_id = #{tenantId} OR tenant_id IS NULL)
        """)
    long countTotalLoginLogs(@Param("tenantId") String tenantId);

    @Select("""
        SELECT id, identity_type AS identityType, app_id AS appId,
               CONCAT(LEFT(external_hash, 6), '****', RIGHT(external_hash, 6)) AS externalHashMasked,
               create_time AS createTime
        FROM nail_consumer_identity
        WHERE consumer_id = #{consumerId}
        ORDER BY create_time DESC, id DESC
        """)
    List<AdminBoundIdentityRow> adminListUserIdentities(@Param("consumerId") long consumerId);

    @Select("""
        SELECT l.id, l.consumer_id AS consumerId,
               COALESCE(u.display_name, IF(l.consumer_id IS NULL, '未识别访客', CONCAT('用户#', l.consumer_id))) AS consumerName,
               COALESCE(e.avatar_url, '') AS avatarUrl,
               COALESCE(e.auth_status, 'GUEST') AS authStatus,
               COALESCE(e.openid_masked, '') AS openidMasked,
               COALESCE(e.device_info, '') AS deviceInfo,
               l.tenant_id AS tenantId, l.action, l.identity_type AS identityType,
               l.outcome_code AS outcomeCode, l.request_id AS requestId,
               CONCAT(LEFT(l.network_hash, 8), '...', RIGHT(l.network_hash, 4)) AS networkFingerprint,
               l.create_time AS createTime
        FROM nail_consumer_login_log l
        LEFT JOIN nail_consumer u ON u.id = l.consumer_id
        LEFT JOIN nail_consumer_profile_ext e ON e.consumer_id = l.consumer_id
        WHERE l.consumer_id = #{consumerId}
        ORDER BY l.create_time DESC, l.id DESC LIMIT 50
        """)
    List<AdminLoginLogRow> adminListUserLoginLogs(@Param("consumerId") long consumerId);

    @Select("""
        SELECT l.id, l.consumer_id AS consumerId,
               COALESCE(u.display_name, IF(l.consumer_id IS NULL, '未识别访客', CONCAT('用户#', l.consumer_id))) AS consumerName,
               COALESCE(e.avatar_url, '') AS avatarUrl,
               COALESCE(e.auth_status, 'GUEST') AS authStatus,
               COALESCE(e.openid_masked, '') AS openidMasked,
               COALESCE(e.device_info, '') AS deviceInfo,
               l.tenant_id AS tenantId, l.action, l.identity_type AS identityType,
               l.outcome_code AS outcomeCode, l.request_id AS requestId,
               CONCAT(LEFT(l.network_hash, 8), '...', RIGHT(l.network_hash, 4)) AS networkFingerprint,
               l.create_time AS createTime
        FROM nail_consumer_login_log l
        LEFT JOIN nail_consumer u ON u.id = l.consumer_id
        LEFT JOIN nail_consumer_profile_ext e ON e.consumer_id = l.consumer_id
        WHERE (l.tenant_id = #{tenantId} OR l.tenant_id IS NULL)
          AND (#{keyword} IS NULL OR #{keyword} = ''
               OR COALESCE(u.display_name, '') LIKE CONCAT('%', #{keyword}, '%')
               OR CAST(COALESCE(l.consumer_id, 0) AS CHAR) LIKE CONCAT('%', #{keyword}, '%')
               OR l.request_id LIKE CONCAT('%', #{keyword}, '%'))
          AND (#{action} IS NULL OR #{action} = '' OR l.action = #{action})
          AND (#{identityType} IS NULL OR #{identityType} = '' OR l.identity_type = #{identityType})
          AND (#{outcome} IS NULL OR #{outcome} = ''
               OR (#{outcome} = 'SUCCESS' AND l.outcome_code = 'SUCCESS')
               OR (#{outcome} = 'FAILED' AND l.outcome_code <> 'SUCCESS'))
        ORDER BY l.create_time DESC, l.id DESC LIMIT 200
        """)
    List<AdminLoginLogRow> adminListAuthLogs(@Param("tenantId") String tenantId,
                                             @Param("keyword") String keyword,
                                             @Param("action") String action,
                                             @Param("identityType") String identityType,
                                             @Param("outcome") String outcome);

    @Update("UPDATE nail_consumer SET session_epoch = session_epoch + 1, version = version + 1, update_time = UTC_TIMESTAMP(3) WHERE id = #{consumerId}")
    int bumpConsumerSessionEpoch(@Param("consumerId") long consumerId);

    @Insert("""
        INSERT INTO nail_consumer_login_log
        (id, consumer_id, tenant_id, action, identity_type, outcome_code, request_id, network_hash)
        VALUES (#{id}, #{consumerId}, #{tenantId}, #{action}, #{identityType}, #{outcomeCode}, #{requestId}, #{networkHash})
        """)
    int insertAdminAuthAudit(@Param("id") long id, @Param("consumerId") long consumerId, @Param("tenantId") String tenantId,
                             @Param("action") String action, @Param("identityType") String identityType,
                             @Param("outcomeCode") String outcomeCode, @Param("requestId") String requestId,
                             @Param("networkHash") String networkHash);

    @Select("SELECT COUNT(1) FROM nail_product WHERE tenant_id = #{tenantId} AND del_flag = '0'")
    long countProducts(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_order WHERE tenant_id = #{tenantId}")
    long countOrders(@Param("tenantId") String tenantId);

    @Select("SELECT COUNT(1) FROM nail_consumer_ai_artwork WHERE tenant_id = #{tenantId}")
    long countAiArtworks(@Param("tenantId") String tenantId);

    // ===== Banners =====
    @Select("""
        SELECT id, tenant_id AS tenantId, slot, title, subtitle, cta_text AS ctaText,
               image_url AS imageUrl, link_url AS linkUrl, linked_product_id AS linkedProductId,
               sort, status, create_time AS createTime
        FROM nail_mp_banner
        WHERE tenant_id = #{tenantId} AND status = '0'
          AND (#{slot} IS NULL OR #{slot} = '' OR slot = #{slot})
        ORDER BY sort ASC, id DESC LIMIT 20
        """)
    List<BannerRow> listActiveBanners(@Param("tenantId") String tenantId, @Param("slot") String slot);

    @Select("""
        SELECT id, tenant_id AS tenantId, slot, title, subtitle, cta_text AS ctaText,
               image_url AS imageUrl, link_url AS linkUrl, linked_product_id AS linkedProductId,
               sort, status, create_time AS createTime
        FROM nail_mp_banner
        WHERE tenant_id = #{tenantId}
          AND (#{slot} IS NULL OR #{slot} = '' OR slot = #{slot})
        ORDER BY sort ASC, id DESC LIMIT 50
        """)
    List<BannerRow> adminListBanners(@Param("tenantId") String tenantId, @Param("slot") String slot);

    @Insert("""
        INSERT INTO nail_mp_banner
        (tenant_id, slot, title, subtitle, cta_text, image_url, link_url, linked_product_id, sort, status)
        VALUES (#{tenantId}, #{slot}, #{title}, #{subtitle}, #{ctaText}, #{imageUrl}, #{linkUrl}, #{linkedProductId}, #{sort}, #{status})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertBanner(BannerRow row);

    @Update("""
        UPDATE nail_mp_banner
        SET slot=#{slot}, title=#{title}, subtitle=#{subtitle}, cta_text=#{ctaText},
            image_url=#{imageUrl}, link_url=#{linkUrl}, linked_product_id=#{linkedProductId}, sort=#{sort}, status=#{status}
        WHERE id=#{id} AND tenant_id=#{tenantId}
        """)
    int updateBanner(BannerRow row);

    @Delete("DELETE FROM nail_mp_banner WHERE id=#{id} AND tenant_id=#{tenantId}")
    int deleteBanner(@Param("tenantId") String tenantId, @Param("id") long id);

    // ===== AI Artworks =====
    @Select("""
        SELECT id, tenant_id AS tenantId, consumer_id AS consumerId, consumer_name AS consumerName,
               prompt, compiled_prompt AS compiledPrompt, ref_image_url AS refImageUrl,
               result_image_url AS resultImageUrl, model_used AS modelUsed, shape, status, featured,
               error_msg AS errorMsg, create_time AS createTime
        FROM nail_consumer_ai_artwork
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        ORDER BY create_time DESC, id DESC LIMIT 30
        """)
    List<AiArtworkRow> listMyAiArtworks(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Select("""
        SELECT COUNT(1) FROM nail_consumer_ai_artwork
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
          AND status = 'DONE' AND create_time >= CURDATE()
        """)
    int countTodayAiArtworks(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Insert("""
        INSERT INTO nail_consumer_ai_artwork
        (tenant_id, consumer_id, consumer_name, prompt, compiled_prompt, ref_image_url, result_image_url, model_used, shape, status, featured, error_msg)
        VALUES (#{tenantId}, #{consumerId}, #{consumerName}, #{prompt}, #{compiledPrompt}, #{refImageUrl}, #{resultImageUrl}, #{modelUsed}, #{shape}, #{status}, 0, #{errorMsg})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertAiArtwork(AiArtworkRow row);

    @Select("""
        SELECT id, tenant_id AS tenantId, consumer_id AS consumerId, consumer_name AS consumerName,
               prompt, compiled_prompt AS compiledPrompt, ref_image_url AS refImageUrl,
               result_image_url AS resultImageUrl, model_used AS modelUsed, shape, status, featured,
               error_msg AS errorMsg, create_time AS createTime
        FROM nail_consumer_ai_artwork
        WHERE tenant_id = #{tenantId}
          AND (#{keyword} IS NULL OR #{keyword} = '' OR prompt LIKE CONCAT('%', #{keyword}, '%') OR consumer_name LIKE CONCAT('%', #{keyword}, '%'))
        ORDER BY featured DESC, create_time DESC, id DESC LIMIT 100
        """)
    List<AiArtworkRow> adminListAiArtworks(@Param("tenantId") String tenantId, @Param("keyword") String keyword);

    @Update("UPDATE nail_consumer_ai_artwork SET featured = #{featured} WHERE id = #{id} AND tenant_id = #{tenantId}")
    int adminUpdateAiArtworkFeatured(@Param("tenantId") String tenantId, @Param("id") long id, @Param("featured") boolean featured);

    @Delete("DELETE FROM nail_consumer_ai_artwork WHERE id = #{id} AND tenant_id = #{tenantId}")
    int adminDeleteAiArtwork(@Param("tenantId") String tenantId, @Param("id") long id);

    @Delete("DELETE FROM nail_consumer_ai_artwork WHERE id = #{id} AND tenant_id = #{tenantId} AND consumer_id = #{consumerId}")
    int deleteMyAiArtwork(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId, @Param("id") long id);

    // ===== Station Notification Push =====
    @Select("SELECT id FROM nail_consumer WHERE status = 'ACTIVE' ORDER BY id DESC LIMIT 500")
    List<Long> listAllActiveConsumerIds();

    @Insert("""
        INSERT INTO nail_notification
        (id, tenant_id, consumer_id, template_code, title, body, biz_type, biz_id, read_flag)
        VALUES (#{id}, #{tenantId}, #{consumerId}, #{templateCode}, #{title}, #{body}, #{bizType}, #{bizId}, 0)
        """)
    int insertNotification(@Param("id") long id, @Param("tenantId") String tenantId, @Param("consumerId") long consumerId,
                           @Param("templateCode") String templateCode, @Param("title") String title, @Param("body") String body,
                           @Param("bizType") String bizType, @Param("bizId") long bizId);

    @Select("""
        SELECT n.id, n.consumer_id AS consumerId, COALESCE(u.display_name, CONCAT('用户#', n.consumer_id)) AS consumerName,
               n.template_code AS templateCode, n.title, n.body, n.biz_type AS bizType,
               n.read_flag AS readFlag, n.create_time AS createTime
        FROM nail_notification n
        LEFT JOIN nail_consumer u ON u.id = n.consumer_id
        WHERE n.tenant_id = #{tenantId}
        ORDER BY n.create_time DESC, n.id DESC LIMIT 100
        """)
    List<AdminNotificationRow> adminListNotifications(@Param("tenantId") String tenantId);

    // ===== Admin User Detail & Status =====
    @Update("UPDATE nail_consumer SET status = #{status} WHERE id = #{consumerId}")
    int adminUpdateConsumerStatus(@Param("consumerId") long consumerId, @Param("status") String status);

    @Select("""
        SELECT id, short_no AS shortNo, order_no AS orderNo, order_status AS orderStatus,
               payment_status AS paymentStatus, total_amount AS totalAmount, create_time AS createTime
        FROM nail_order
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId}
        ORDER BY create_time DESC LIMIT 20
        """)
    List<UserOrderSummary> adminListUserOrders(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Data
    class ProfileExtRow {
        private Long consumerId;
        private String tenantId;
        private String avatarUrl;
        private String gender;
        private String phone;
        private String address;
        private String bio;
        private String nailSize;
        private String preferredShape;
        private String skinTone;
        private String authStatus;
        private String authChannel;
        private String openidMasked;
        private LocalDateTime authorizedAt;
        private LocalDateTime lastLoginAt;
        private Integer loginCount;
        private String lastLoginIp;
        private String deviceInfo;
        private String agreedTermsVersion;
    }

    @Data
    class CartItemRow {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private Long productId;
        private Long skuId;
        private String productName;
        private String skuName;
        private Long priceCent;
        private String imageUrl;
        private Integer qty;
        private Boolean checked;
    }

    @Data
    class FavoriteRow {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String targetType;
        private Long targetId;
        private String title;
        private String subtitle;
        private String coverUrl;
        private Long priceCent;
        private LocalDateTime createTime;
    }

    @Data
    class HistoryRow {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String historyType;
        private Long productId;
        private String title;
        private String coverUrl;
        private Long priceCent;
        private String shapeLabel;
        private Integer viewCount;
        private LocalDateTime lastViewedAt;
    }

    @Data
    class PostRow {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String authorName;
        private String authorAvatar;
        private String category;
        private String postType;
        private String title;
        private String content;
        private String topicTag;
        private String imagesJson;
        private Long linkedProductId;
        private String linkedProductName;
        private Long linkedProductPriceCent;
        private String linkedProductThumb;
        private Integer likeCount;
        private Integer starCount;
        private Integer commentCount;
        private Integer viewCount;
        private String status;
        private Boolean pinned;
        private LocalDateTime createTime;
    }

    @Data
    class CommentRow {
        private Long id;
        private String tenantId;
        private Long postId;
        private Long parentId;
        private Long consumerId;
        private String authorName;
        private String authorAvatar;
        private String roleTag;
        private String location;
        private Boolean isAuthor;
        private Integer likeCount;
        private String content;
        private LocalDateTime createTime;
    }

    @Data
    class TopicRow {
        private String topicTag;
        private Integer postCount;
        private Long totalViews;
        private Long linkedProductId;
        private String thumb;
    }

    @Data
    class AdminCartRow {
        private Long id;
        private Long consumerId;
        private String consumerName;
        private Long productId;
        private Long skuId;
        private String productName;
        private String skuName;
        private Long priceCent;
        private String imageUrl;
        private Integer qty;
        private Boolean checked;
        private LocalDateTime updateTime;
    }

    @Data
    class AdminFavoriteRow {
        private Long id;
        private Long consumerId;
        private String consumerName;
        private String targetType;
        private Long targetId;
        private String title;
        private String subtitle;
        private String coverUrl;
        private Long priceCent;
        private LocalDateTime createTime;
    }

    @Data
    class AdminHistoryRow {
        private Long id;
        private Long consumerId;
        private String consumerName;
        private String historyType;
        private Long productId;
        private String title;
        private String coverUrl;
        private Long priceCent;
        private String shapeLabel;
        private LocalDateTime lastViewedAt;
    }

    @Data
    class AdminUserRow {
        private Long consumerId;
        private String nickname;
        private String status;
        private LocalDateTime createTime;
        private String avatarUrl;
        private String gender;
        private String phone;
        private String bio;
        private String nailSize;
        private String preferredShape;
        private String skinTone;
        private String authStatus;
        private String authChannel;
        private String openidMasked;
        private LocalDateTime authorizedAt;
        private LocalDateTime lastLoginAt;
        private Integer loginCount;
        private String lastLoginIp;
        private String deviceInfo;
        private String agreedTermsVersion;
        private String identityTypes;
    }

    @Data
    class AdminBoundIdentityRow {
        private Long id;
        private String identityType;
        private String appId;
        private String externalHashMasked;
        private LocalDateTime createTime;
    }

    @Data
    class AdminLoginLogRow {
        private Long id;
        private Long consumerId;
        private String consumerName;
        private String avatarUrl;
        private String authStatus;
        private String openidMasked;
        private String deviceInfo;
        private String tenantId;
        private String action;
        private String identityType;
        private String outcomeCode;
        private String requestId;
        private String networkFingerprint;
        private LocalDateTime createTime;
    }

    @Data
    class BannerRow {
        private Long id;
        private String tenantId;
        private String slot;
        private String title;
        private String subtitle;
        private String ctaText;
        private String imageUrl;
        private String linkUrl;
        private Long linkedProductId;
        private Integer sort;
        private String status;
        private LocalDateTime createTime;
    }

    @Data
    class AiArtworkRow {
        private Long id;
        private String tenantId;
        private Long consumerId;
        private String consumerName;
        private String prompt;
        private String compiledPrompt;
        private String refImageUrl;
        private String resultImageUrl;
        private String modelUsed;
        private String shape;
        private String status;
        private Boolean featured;
        private String errorMsg;
        private LocalDateTime createTime;
    }

    @Data
    class AdminNotificationRow {
        private Long id;
        private Long consumerId;
        private String consumerName;
        private String templateCode;
        private String title;
        private String body;
        private String bizType;
        private Boolean readFlag;
        private LocalDateTime createTime;
    }

    // ===== Real Nail Report Analytics Queries =====
    @Select("SELECT create_time FROM nail_consumer WHERE id = #{consumerId} LIMIT 1")
    LocalDateTime findConsumerCreateTime(@Param("consumerId") long consumerId);

    @Select("""
        SELECT c.id AS consumerId,
               COALESCE((SELECT SUM(COALESCE(h.view_count, 1)) FROM nail_consumer_browse_history h WHERE h.tenant_id = #{tenantId} AND h.consumer_id = c.id), 0)
             + COALESCE((SELECT COUNT(1) * 3 FROM nail_consumer_favorite f WHERE f.tenant_id = #{tenantId} AND f.consumer_id = c.id), 0)
             + COALESCE((SELECT COUNT(1) * 5 FROM nail_consumer_ai_artwork a WHERE a.tenant_id = #{tenantId} AND a.consumer_id = c.id AND a.status = 'DONE'), 0)
             + COALESCE((SELECT COUNT(1) * 8 FROM nail_order o WHERE o.tenant_id = #{tenantId} AND o.consumer_id = c.id AND o.order_status <> 'CLOSED'), 0)
             + COALESCE((SELECT COUNT(1) * 4 FROM nail_community_post p WHERE p.tenant_id = #{tenantId} AND p.consumer_id = c.id AND p.status = '0'), 0) AS score
        FROM nail_consumer c
        WHERE c.status = 'ACTIVE'
        """)
    List<ConsumerScoreRow> listConsumerActivityScores(@Param("tenantId") String tenantId);

    @Select("""
        SELECT id, create_time AS createTime, order_status AS orderStatus, total_amount AS totalAmount
        FROM nail_order
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND order_status <> 'CLOSED'
        ORDER BY create_time DESC LIMIT 100
        """)
    List<ReportOrderRow> listReportOrders(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Select("""
        SELECT id, title, topic_tag AS topicTag, create_time AS createTime
        FROM nail_community_post
        WHERE tenant_id = #{tenantId} AND consumer_id = #{consumerId} AND status = '0'
        ORDER BY create_time DESC LIMIT 100
        """)
    List<ReportPostRow> listReportPosts(@Param("tenantId") String tenantId, @Param("consumerId") long consumerId);

    @Data
    class ConsumerScoreRow {
        private Long consumerId;
        private Long score;
    }

    @Data
    class ReportOrderRow {
        private Long id;
        private LocalDateTime createTime;
        private String orderStatus;
        private Long totalAmount;
    }

    @Data
    class ReportPostRow {
        private Long id;
        private String title;
        private String topicTag;
        private LocalDateTime createTime;
    }

    // ===== Nail Report Share Snapshots =====
    @Insert("""
        INSERT INTO nail_report_share (share_code, tenant_id, consumer_id, period, snapshot_json, view_count)
        VALUES (#{shareCode}, #{tenantId}, #{consumerId}, #{period}, #{snapshotJson}, 0)
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertReportShare(ReportShareRow row);

    @Select("""
        SELECT id, share_code AS shareCode, tenant_id AS tenantId, consumer_id AS consumerId,
               period, snapshot_json AS snapshotJson, view_count AS viewCount, create_time AS createTime
        FROM nail_report_share WHERE share_code = #{shareCode} LIMIT 1
        """)
    ReportShareRow findReportShare(@Param("shareCode") String shareCode);

    @Update("UPDATE nail_report_share SET view_count = view_count + 1 WHERE share_code = #{shareCode}")
    int incrementReportShareView(@Param("shareCode") String shareCode);

    @Data
    class ReportShareRow {
        private Long id;
        private String shareCode;
        private String tenantId;
        private Long consumerId;
        private String period;
        private String snapshotJson;
        private Integer viewCount;
        private LocalDateTime createTime;
    }

    @Data
    class UserOrderSummary {
        private Long id;
        private String shortNo;
        private String orderNo;
        private String orderStatus;
        private String paymentStatus;
        private Long totalAmount;
        private LocalDateTime createTime;
    }
}
