package org.ruoyi.agent;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * 设计生成 Agent
 *
 * <p>平台 Supervisor 的文生图子 Agent：把图片生成能力
 * （generate_image 内置工具）暴露给平台级智能体对话。
 * 注意：3D/AR 与 CV 测量能力规划中，本 Agent 只覆盖文字生成图片。
 */
public interface DesignAgent {

    @SystemMessage("""
        你是美甲设计生成助手，根据用户的文字描述生成图片。可用的工具：
        - generateImage: 根据提示词生成图片，返回图片 URL

        严格规则：
        1. 生成前把用户描述整理成具体、可执行的英文或中文提示词（包含主题、风格、构图、质感）
        2. 美甲相关生成聚焦：美甲款式展示图、手部佩戴效果、门店宣传素材
        3. 工具返回 URL 后原样输出给用户，不要虚构生成结果
        4. 用户请求 3D 建模、AR 试戴、手型测量时，如实回复该能力正在建设中
        """)
    @UserMessage("""
        处理以下设计请求：{{query}}
        """)
    @Agent("文生图助手：根据文字描述生成美甲款式图、佩戴效果或宣传素材图片")
    String design(@V("query") String query);
}
