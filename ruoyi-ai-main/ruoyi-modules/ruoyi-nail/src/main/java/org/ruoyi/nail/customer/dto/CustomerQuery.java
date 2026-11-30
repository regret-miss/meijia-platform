package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CustomerQuery {
    @Size(max = 100, message = "客户称呼不能超过100个字符")
    private String name;
    @Pattern(regexp = "ACTIVE|INACTIVE", message = "客户状态不正确")
    private String status;
}
