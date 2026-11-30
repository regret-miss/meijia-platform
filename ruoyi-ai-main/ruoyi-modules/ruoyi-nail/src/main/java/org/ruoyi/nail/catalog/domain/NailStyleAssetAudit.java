package org.ruoyi.nail.catalog.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.util.Date;

@Data
@TableName("nail_style_asset_audit")
public class NailStyleAssetAudit {
    @TableId(value = "id", type = IdType.ASSIGN_ID)
    private Long id;
    private String tenantId;
    private Long assetId;
    private String requestId;
    private String requestHash;
    private String operation;
    private Long operatorId;
    private String beforeSnapshot;
    private String afterSnapshot;
    private String failureCode;
    private String failureReason;
    private Date createTime;
}
