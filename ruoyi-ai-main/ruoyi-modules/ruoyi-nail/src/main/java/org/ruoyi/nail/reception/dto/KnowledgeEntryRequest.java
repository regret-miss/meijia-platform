package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class KnowledgeEntryRequest {
    @NotBlank
    @Size(max = 200)
    private String title;
    @NotBlank
    @Pattern(regexp = "FAQ|TERM|STYLE|ADDRESS|BUSINESS_HOURS|POLICY|OTHER")
    private String entryType;
    @NotBlank
    @Size(max = 20000)
    private String content;
    @Size(max = 2000)
    private String tagsJson;
    @Pattern(regexp = "DRAFT")
    private String status = "DRAFT";
}
