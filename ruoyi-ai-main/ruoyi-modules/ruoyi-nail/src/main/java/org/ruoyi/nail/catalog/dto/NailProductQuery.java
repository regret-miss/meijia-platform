package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NailProductQuery {
    @Size(max = 100, message = "商品名称不能超过100个字符")
    private String name;
    @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{1,31}", message = "商品类型格式不正确")
    private String productType;
    @Pattern(regexp = "0|1", message = "商品状态不正确")
    private String status;
}
