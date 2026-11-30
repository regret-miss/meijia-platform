package org.ruoyi.nail.reception.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.web.multipart.MultipartFile;

@Data
public class KnowledgeDocumentUploadRequest {
    @NotNull(message = "请选择要导入的文档")
    private MultipartFile file;
    @NotBlank
    @Pattern(regexp = "FAQ|TERM|STYLE|ADDRESS|BUSINESS_HOURS|POLICY|OTHER")
    private String entryType = "OTHER";
    @Size(max = 2000)
    private String tagsJson = "[]";
}
