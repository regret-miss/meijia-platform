package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class NailStyleAssetMetadataRequest {
    @NotBlank(message = "请输入款式名称")
    @Size(max = 160, message = "款式名称不能超过160个字符")
    private String name;
    @Size(max = 64, message = "款式分类不能超过64个字符")
    private String category = "";
    @Size(max = 64, message = "款式风格不能超过64个字符")
    private String style = "";
    @Size(max = 64, message = "色系不能超过64个字符")
    private String colorFamily = "";
    @Size(max = 32, message = "甲型不能超过32个字符")
    private String nailShape = "";
    @Size(max = 32, message = "工艺不能超过32个字符")
    private String craft = "";
    @Size(max = 30, message = "标签数量不能超过30个")
    private List<@NotBlank(message = "标签不能为空") @Size(max = 64, message = "单个标签不能超过64个字符") String> tags = new ArrayList<>();
    @NotBlank(message = "请选择版权状态")
    @Pattern(regexp = "ORIGINAL|AUTHORIZED|RESTRICTED|UNKNOWN", message = "版权状态不正确")
    private String copyrightStatus;
    @NotNull(message = "请选择是否允许AI使用")
    private Boolean aiUsable = false;
    @NotBlank(message = "请选择资产状态")
    @Pattern(regexp = "ACTIVE|INACTIVE", message = "资产状态不正确")
    private String status = "ACTIVE";
}
