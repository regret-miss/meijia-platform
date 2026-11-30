package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class NailServiceVariantRequest {
    @NotBlank(message = "请输入价目名称")
    @Size(max = 100, message = "价目名称不能超过100个字符")
    private String name;
    @NotNull(message = "请输入价格")
    @Min(value = 0, message = "价格不能小于0")
    @Max(value = 100000000, message = "价格超出允许范围")
    private Integer priceCent;
    @NotNull(message = "请输入服务时长")
    @Min(value = 5, message = "服务时长不能少于5分钟")
    @Max(value = 1440, message = "服务时长不能超过1440分钟")
    private Integer durationMinute;
    @Size(max = 200, message = "可服务技师数量过多")
    private List<@Positive(message = "技师ID必须为正整数") Long> technicianIds = new ArrayList<>();
    @Pattern(regexp = "0|1", message = "价目状态不正确")
    private String status = "0";
    @Min(value = 0, message = "排序值不能小于0")
    @Max(value = 9999, message = "排序值不能超过9999")
    private Integer sort = 0;
}
