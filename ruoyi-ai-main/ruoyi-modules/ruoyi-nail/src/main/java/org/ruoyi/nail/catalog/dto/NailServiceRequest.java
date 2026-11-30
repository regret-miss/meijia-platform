package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class NailServiceRequest {
    @NotBlank(message = "请输入服务编码")
    @Pattern(regexp = "[A-Za-z0-9_-]{2,64}", message = "服务编码仅支持2到64位字母、数字、下划线和短横线")
    private String serviceCode;
    @NotBlank(message = "请输入服务名称")
    @Size(max = 100, message = "服务名称不能超过100个字符")
    private String name;
    @Size(max = 1000, message = "服务说明不能超过1000个字符")
    private String description = "";
    @Pattern(regexp = "0|1", message = "服务状态不正确")
    private String status = "0";
    @Min(value = 0, message = "排序值不能小于0")
    @Max(value = 9999, message = "排序值不能超过9999")
    private Integer sort = 0;
}
