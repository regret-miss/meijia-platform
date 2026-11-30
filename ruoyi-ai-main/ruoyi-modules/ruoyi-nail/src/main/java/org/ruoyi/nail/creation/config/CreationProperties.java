package org.ruoyi.nail.creation.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Data
@ConfigurationProperties(prefix = "nail.creation")
public class CreationProperties {

    private boolean enabled = false;
    private String provider = "mock";
    private String model = "mock-nail-v1";
    private int workerConcurrencyPerTenant = 2;
    private int queueMaxPerTenant = 10;
    private Duration taskTimeout = Duration.ofMinutes(5);
    private int retryMax = 1;
    private String promptTemplateVersion = "nail-designer-v3";
    private String promptProfile = "auto";
    private double sharpenAmount = 0D;
    private MockMode mockMode = MockMode.SUCCESS;
    private Volcengine volcengine = new Volcengine();
    private PromptDirector promptDirector = new PromptDirector();
    private StyleAnchor styleAnchor = new StyleAnchor();
    private QualityGate qualityGate = new QualityGate();
    private ChatGateway chatGateway = new ChatGateway();

    public enum MockMode {
        SUCCESS,
        PARTIAL,
        FAILURE
    }

    @Data
    public static class PromptDirector {
        /** 是否启用 LLM 视觉导演（将口语中文与工艺约束转译为小红书自然光实拍镜头脚本）；失败自动降级回静态模板。 */
        private boolean enabled = false;
        private String modelName = "deepseek-flash";
        private Duration timeout = Duration.ofSeconds(8);
    }

    @Data
    public static class StyleAnchor {
        /** 是否启用小红书实拍手姿/光影母版垫图（未上传参考图时自动匹配构图与光影锚点）。 */
        private boolean enabled = false;
        private String dir = "data/style-anchors";
    }

    @Data
    public static class QualityGate {
        /** 是否启用 VLM 视觉质检（4 维度打分淘汰畸形手/塑料感/文字水印废片）。 */
        private boolean enabled = false;
        private String visionModelName = "";
        private int passScore = 75;
        private int defaultCandidates = 2;
        private int maxAutoRetries = 1;
        private Duration timeout = Duration.ofSeconds(12);
    }

    @Data
    public static class ChatGateway {
        /** 通过 ruoyi-chat ImageServiceFactory 桥接的外部强生图模型（如 Atlas GPT-Image-2）。 */
        private String textToImageModel = "openai/gpt-image-2/text-to-image";
        private String editModel = "openai/gpt-image-2/edit";
    }

    @Data
    public static class Volcengine {
        /** 火山方舟 API Key，生产环境经配置中心或环境变量注入，不得入库明文。 */
        private String apiKey = "";
        private String baseUrl = "https://ark.cn-beijing.volces.com/api/v3";
        /** 主力生图模型（默认 Doubao-Seedream-5.5 旗舰） */
        private String model = "doubao-seedream-5-5-261028";
        /** Seedream 5.0 Pro 艺术高定模型（用于 5.0 Pro 切换、混合绘板与一级容灾降级） */
        private String proModel = "doubao-seedream-5-0-pro-260628";
        /** 精准多轮编辑 / 双图上手融合 / 真手试戴优先模型（默认 5.5） */
        private String editModel = "doubao-seedream-5-5-261028";
        /** 原生透明背景与图层拆分专用模型（必须支持 5.5 RGBA / layer_decomposition） */
        private String layerModel = "doubao-seedream-5-5-261028";
        private List<String> fallbackModels = new ArrayList<>();
        /** 5.5 图层拆分/2K 高精出图官方建议超时 >= 300s */
        private Duration requestTimeout = Duration.ofMinutes(5);
        private Duration connectTimeout = Duration.ofSeconds(15);
    }
}
