package com.macro.mall.ai.memory;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Redis 版会话记忆。
 *
 * <pre>
 * key   : ai:conv:{user}:{conversationId}
 * type  : List
 * value : JSON {"role":"user","content":"..."}
 * TTL   : 1 小时
 * 限制  : 最近 20 条 / 最多 4000 字符
 * </pre>
 *
 * <p>key 里带当前登录用户，客户端只能读到自己名下的会话；
 * 即使拿到别人的 conversationId，也查不到别人的历史。</p>
 *
 * <p>Redis 不可用时只记录 warn 并返回空历史，聊天降级为单轮，
 * 不让“记忆”故障拖垮主链路。
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);

    private static final String KEY_PREFIX = "ai:conv:";
    private static final Duration TTL = Duration.ofHours(1);
    private static final int MAX_MESSAGES = 20;
    private static final int MAX_HISTORY_CHARS = 4000;
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public ConversationService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * 校验/生成 conversationId。
     *
     * <p>只允许字母、数字、下划线和短横线，避免把用户输入直接拼进 Redis key。
     */
    public String normalizeId(String conversationId) {
        if (StringUtils.hasText(conversationId)
                && SAFE_ID.matcher(conversationId).matches()) {
            return conversationId;
        }
        return "conv-" + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 读取当前用户最近的历史消息；Redis 故障时返回空列表。
     */
    public List<ConversationMessage> load(String userId, String conversationId) {
        if (!StringUtils.hasText(userId)
                || !StringUtils.hasText(conversationId)
                || !SAFE_ID.matcher(conversationId).matches()) {
            return Collections.emptyList();
        }

        try {
            List<String> rawMessages = redisTemplate.opsForList()
                    .range(key(userId, conversationId), -MAX_MESSAGES, -1);
            if (rawMessages == null || rawMessages.isEmpty()) {
                return Collections.emptyList();
            }

            List<ConversationMessage> messages = new ArrayList<>();
            for (String raw : rawMessages) {
                try {
                    messages.add(objectMapper.readValue(raw, ConversationMessage.class));
                } catch (Exception e) {
                    log.warn("Skip malformed conversation message, conversationId={}", conversationId);
                }
            }
            return trimByChars(messages);
        } catch (Exception e) {
            log.warn("Load conversation memory failed, conversationId={}, message={}",
                    conversationId, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 给当前用户追加一条消息并刷新 TTL；Redis 故障时静默降级。
     */
    public void append(String userId, String conversationId, String role, String content) {
        if (!StringUtils.hasText(userId)
                || !StringUtils.hasText(conversationId)
                || !SAFE_ID.matcher(conversationId).matches()
                || !StringUtils.hasText(role)
                || !StringUtils.hasText(content)) {
            return;
        }

        try {
            String key = key(userId, conversationId);
            String value = objectMapper.writeValueAsString(new ConversationMessage(role, content));
            redisTemplate.opsForList().rightPush(key, value);
            redisTemplate.opsForList().trim(key, -MAX_MESSAGES, -1);
            redisTemplate.expire(key, TTL);
        } catch (Exception e) {
            log.warn("Append conversation memory failed, conversationId={}, role={}, message={}",
                    conversationId, role, e.getMessage());
        }
    }

    private List<ConversationMessage> trimByChars(List<ConversationMessage> messages) {
        List<ConversationMessage> result = new ArrayList<>();
        int chars = 0;

        // 从最新一条往前取，保证追问时最近的上下文一定在
        for (int i = messages.size() - 1; i >= 0; i--) {
            ConversationMessage message = messages.get(i);
            int length = message.content() == null ? 0 : message.content().length();
            if (!result.isEmpty() && chars + length > MAX_HISTORY_CHARS) {
                break;
            }
            result.add(0, message);
            chars += length;
        }
        return result;
    }

    private String key(String userId, String conversationId) {
        return KEY_PREFIX + userPart(userId) + ":" + conversationId;
    }

    /**
     * 用户 ID 可能含中文/邮箱/冒号；做一个可读的安全化并附加 hash，避免 key 注入和碰撞。
     */
    private String userPart(String userId) {
        String safe = userId.replaceAll("[^A-Za-z0-9_.-]", "_");
        return safe + "-" + Integer.toHexString(userId.hashCode());
    }
}
