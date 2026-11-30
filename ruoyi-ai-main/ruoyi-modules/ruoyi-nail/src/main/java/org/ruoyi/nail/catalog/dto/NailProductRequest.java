package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NailProductRequest {
    @NotBlank(message = "请输入商品编码")
    @Pattern(regexp = "[A-Za-z0-9_-]{2,64}", message = "商品编码仅支持2到64位字母、数字、下划线和短横线")
    private String productCode;
    @NotBlank(message = "请输入商品名称")
    @Size(max = 100, message = "商品名称不能超过100个字符")
    private String name;
    @NotBlank(message = "请选择商品类型")
    @Pattern(regexp = "[A-Za-z][A-Za-z0-9_]{1,31}", message = "商品类型仅支持2到32位字母、数字和下划线")
    private String productType;
    @Size(max = 1000, message = "商品说明不能超过1000个字符")
    private String description = "";
    @Positive(message = "商品主图资产ID必须为正数")
    private Long coverAssetId;
    @Pattern(regexp = "0|1", message = "商品状态不正确")
    private String status = "0";
    @Min(value = 0, message = "商品排序不能小于0")
    @Max(value = 999999, message = "商品排序不能大于999999")
    @NotNull(message = "商品排序不能为空")
    private Integer sort = 0;
}
