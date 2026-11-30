package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NailStyleAssetQuery {
    @Size(max = 160, message = "款式名称不能超过160个字符")
    private String name;
    @Size(max = 64, message = "款式分类不能超过64个字符")
    private String category;
    @Size(max = 64, message = "款式风格不能超过64个字符")
    private String style;
    @Pattern(regexp = "ORIGINAL|AUTHORIZED|RESTRICTED|UNKNOWN", message = "版权状态不正确")
    private String copyrightStatus;
    @Pattern(regexp = "ACTIVE|INACTIVE", message = "资产状态不正确")
    private String status;
}
