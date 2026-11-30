package org.ruoyi.nail.customer.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateManualCustomerRequest {
    @NotBlank(message = "请输入客户称呼")
    @Size(max = 100, message = "客户称呼不能超过100个字符")
    private String name;
    @Size(max = 64, message = "脱敏手机号不能超过64个字符")
    private String phoneMasked = "";
}
