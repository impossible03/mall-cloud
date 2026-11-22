package com.macro.mall.ai.prompt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 加载并缓存系统提示词。
 *
 * <p>提示词放在 {@code classpath:prompts/after-sales-system.txt}，
 * 启动时读一次；文件不存在或为空直接启动失败，避免线上悄悄用空 Prompt。
 *
 * <p>这样做的好处：
 * <ul>
 *   <li>Prompt 与 Java 代码分离，改文案不用改类；</li>
 *   <li>可以单独做版本管理、对比、回滚；</li>
 *   <li>打包进 jar，部署时不需要额外挂载文件。</li>
 * </ul>
 */
@Service
public class PromptService {

    private static final Logger log = LoggerFactory.getLogger(PromptService.class);

    private final String systemPrompt;
    private final String version;

    public PromptService(
            @Value("classpath:prompts/after-sales-system.txt") Resource resource,
            @Value("${ai.prompt.version:v1}") String version) {
        this.version = version;
        this.systemPrompt = load(resource);
        log.info("Loaded AI system prompt, version={}, file={}, length={}",
                version, resource.getFilename(), systemPrompt.length());
    }

    public String systemPrompt() {
        return systemPrompt;
    }

    public String version() {
        return version;
    }

    private String load(Resource resource) {
        if (!resource.exists()) {
            throw new IllegalStateException("AI system prompt not found: " + resource);
        }
        try (InputStream inputStream = resource.getInputStream()) {
            String text = StreamUtils.copyToString(inputStream, StandardCharsets.UTF_8).trim();
            if (!StringUtils.hasText(text)) {
                throw new IllegalStateException("AI system prompt is empty: " + resource);
            }
            return text;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load AI system prompt: " + resource, e);
        }
    }
}
