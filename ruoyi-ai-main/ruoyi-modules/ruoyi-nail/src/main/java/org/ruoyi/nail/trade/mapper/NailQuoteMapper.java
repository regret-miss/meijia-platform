package org.ruoyi.nail.trade.mapper;

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.ruoyi.nail.trade.domain.NailQuote;

@InterceptorIgnore(tenantLine = "true")
@Mapper
public interface NailQuoteMapper {

    @Select("""
        SELECT * FROM nail_quote WHERE tenant_id = #{tenantId} AND id = #{quoteId}
        """)
    NailQuote find(@Param("tenantId") String tenantId, @Param("quoteId") Long quoteId);

    @Insert("""
        INSERT INTO nail_quote (id, tenant_id, consumer_id, items, item_amount, fee_amount, shipping_amount,
        total_amount, currency, quote_hash, status, expires_at, version)
        VALUES (#{q.id}, #{q.tenantId}, #{q.consumerId}, #{q.items}, #{q.itemAmount}, #{q.feeAmount}, #{q.shippingAmount},
        #{q.totalAmount}, #{q.currency}, #{q.quoteHash}, #{q.status}, #{q.expiresAt}, 0)
        """)
    int insert(@Param("q") NailQuote quote);

    /** Consume only when still ACTIVE; a concurrent order wins and the loser refreshes its quote. */
    @Update("""
        UPDATE nail_quote SET status = 'CONSUMED', version = version + 1
        WHERE tenant_id = #{tenantId} AND id = #{quoteId} AND status = 'ACTIVE' AND expires_at > NOW(3)
        """)
    int consume(@Param("tenantId") String tenantId, @Param("quoteId") Long quoteId);

    @Update("""
        UPDATE nail_quote SET status = 'EXPIRED' WHERE tenant_id = #{tenantId} AND status = 'ACTIVE' AND expires_at &lt;= NOW(3)
        """)
    int expireDue(@Param("tenantId") String tenantId);
}
