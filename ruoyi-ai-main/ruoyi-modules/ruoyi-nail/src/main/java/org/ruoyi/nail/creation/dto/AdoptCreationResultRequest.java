package org.ruoyi.nail.creation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

@Data
public class AdoptCreationResultRequest {
    @NotBlank(message = "请输入款式名称")
    @Size(max = 160, message = "款式名称不能超过160个字符")
    private String name;
    @Size(max = 64) private String category = "";
    @Size(max = 64) private String style = "";
    @Size(max = 64) private String colorFamily = "";
    @Size(max = 32) private String nailShape = "";
    @Size(max = 32) private String craft = "";
    @Size(max = 30)
    private List<@NotBlank @Size(max = 64) String> tags = new ArrayList<>();
    @NotBlank
    @Pattern(regexp = "ORIGINAL|AUTHORIZED|RESTRICTED|UNKNOWN", message = "版权状态不正确")
    private String copyrightStatus;
    @NotNull
    private Boolean aiUsable = false;
    @NotBlank
    @Pattern(regexp = "ACTIVE|INACTIVE", message = "资产状态不正确")
    private String status = "ACTIVE";
    @Size(max = 500)
    private String reviewNote = "";
}
