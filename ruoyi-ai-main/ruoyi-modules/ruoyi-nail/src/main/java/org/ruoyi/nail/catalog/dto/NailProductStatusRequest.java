package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class NailProductStatusRequest {
    @NotBlank(message = "请选择商品状态")
    @Pattern(regexp = "0|1", message = "商品状态不正确")
    private String status;
}
