package org.ruoyi.mcp.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import lombok.extern.slf4j.Slf4j;
import org.ruoyi.common.chat.domain.bo.chat.ChatModelBo;
import org.ruoyi.common.chat.domain.vo.chat.ChatModelVo;
import org.ruoyi.common.chat.entity.image.ImageContext;
import org.ruoyi.common.chat.service.chat.IChatModelService;
import org.ruoyi.common.chat.service.image.IImageGenerationService;
import org.ruoyi.common.core.utils.SpringUtils;
import org.ruoyi.common.chat.factory.ImageServiceFactory;
import org.ruoyi.mcp.service.core.BuiltinToolProvider;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 文生图工具（平台智能体入口）。
 *
 * <p>把 chat 模块的图片生成链路（{@link ImageServiceFactory} + chat_model
 * 分类为 image 的模型）按 {@link BuiltinToolProvider} 规范暴露给平台
 * Supervisor Agent。
 *
 * <p>模型选择：使用 chat_model 中分类为 image 的第一个模型作为默认图片模型；
 * 供应商协议差异由 {@link ImageServiceFactory} 按 providerCode 分发。
 * 与 ExecuteSqlQueryTool 相同，依赖通过 {@link SpringUtils} 延迟获取，
 * 以兼容 BuiltinToolRegistry 的无参构造反射实例化。
 */
@Slf4j
@Component
public class ImageGenerationTool implements BuiltinToolProvider {

    public static final String TOOL_NAME = "generate_image";
    private static final String IMAGE_CATEGORY = "image";

    @Override
    public String getToolName() {
        return TOOL_NAME;
    }

    @Override
    public String getDisplayName() {
        return "图片生成";
    }

    @Override
    public String getDescription() {
        return "根据文字描述生成图片，返回图片 URL。使用 chat_model 中分类为 image 的默认模型。";
    }

    @Tool("根据文字描述生成一张图片并返回图片 URL。prompt 需要具体描述主题、风格、构图与质感")
    public String generateImage(@P("图片内容的详细描述") String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return "错误：图片描述不能为空";
        }
        try {
            ChatModelVo model = defaultImageModel();
            if (model == null) {
                return "未配置图片生成模型，请联系管理员在模型管理中添加分类为 image 的模型";
            }
            IImageGenerationService service = SpringUtils.getBean(ImageServiceFactory.class)
                .getOriginalService(model.getProviderCode());
            String url = service.generateImage(ImageContext.builder()
                .chatModelVo(model)
                .prompt(prompt)
                .build());
            if (url == null || url.isBlank()) {
                return "图片生成失败：供应商未返回结果";
            }
            return url;
        } catch (RuntimeException failure) {
            log.warn("Image generation tool failed, type={}", failure.getClass().getSimpleName());
            return "图片生成失败：" + failure.getMessage();
        }
    }

    private ChatModelVo defaultImageModel() {
        ChatModelBo query = new ChatModelBo();
        query.setCategory(IMAGE_CATEGORY);
        List<ChatModelVo> models = SpringUtils.getBean(IChatModelService.class).queryList(query);
        return models == null || models.isEmpty() ? null : models.get(0);
    }
}
