package org.ruoyi.nail.catalog.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.web.multipart.MultipartFile;

@Data
@EqualsAndHashCode(callSuper = true)
public class NailStyleAssetUploadRequest extends NailStyleAssetMetadataRequest {
    @NotNull(message = "请选择要上传的图片")
    private MultipartFile file;
}
