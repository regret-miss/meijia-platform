package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NailProductSkuRequest {
    @NotBlank(message = "请输入SKU编码")
    @Pattern(regexp = "[A-Za-z0-9_-]{2,64}", message = "SKU编码仅支持2到64位字母、数字、下划线和短横线")
    private String skuCode;
    @NotBlank(message = "请输入SKU名称")
    @Size(max = 100, message = "SKU名称不能超过100个字符")
    private String name;
    @NotNull(message = "请输入销售价格")
    @Min(value = 0, message = "销售价格不能小于0")
    @Max(value = 100000000, message = "销售价格超出允许范围")
    private Integer priceCent;
    @NotNull(message = "请输入库存数量")
    @Min(value = 0, message = "库存数量不能小于0")
    @Max(value = 1000000000, message = "库存数量超出允许范围")
    private Integer stockQuantity;
    @Pattern(regexp = "0|1", message = "SKU状态不正确")
    private String status = "0";
}
