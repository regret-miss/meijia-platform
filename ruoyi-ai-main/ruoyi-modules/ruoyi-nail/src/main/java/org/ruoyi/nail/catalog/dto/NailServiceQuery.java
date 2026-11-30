package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class NailServiceQuery {
    private String name;
    @Pattern(regexp = "0|1", message = "服务状态不正确")
    private String status;
}
