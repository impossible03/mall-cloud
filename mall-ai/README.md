# mall-ai

> 电商系统 `mall-cloud` 中的 AI 售后助手服务：基于 DeepSeek + BGE-M3 + Redis，实现售后 FAQ 的 RAG 问答、多轮会话、用户级历史隔离和引用来源。

这不是一个 Agent 框架，也不是模型训练项目。它是一个**落在真实微服务项目里的 AI 应用层**：

- 模型负责生成；
- 检索负责提供事实；
- Redis 负责会话状态；
- 网关负责鉴权；
- 评测负责证明它真的能用。

---

## 一、功能

| 能力 | 说明 |
| --- | --- |
| 售后问答 | 退换货、运费、生鲜、定制、保修、发票、拒收等 |
| RAG | 20 条售后 FAQ 切块、embedding、cosine 检索、topK 注入 |
| 引用来源 | 回答返回 `sources`，前端显示“参考资料” |
| 多轮会话 | `conversationId` + Redis 历史，支持“那如果变质了呢”这类追问 |
| 用户隔离 | Redis key 带当前用户，test/test2 互相看不到历史 |
| 历史读取 | `GET /ai/chat/history`，页面重进可恢复当前用户会话 |
| 流式输出 | `POST /ai/chat/stream`，SSE `meta -> delta -> done` |
| 降级 | 无 Key 用 mock；Redis 挂掉退化为单轮；embedding 失败退化为普通聊天 |
| 网关鉴权 | `/ai/chat/**` 会员可访问，`/ai/admin/**` 仅管理员 |

---

## 二、架构

```mermaid
flowchart LR
    MP[小程序<br/>pages/ai/chat.vue] --> GW[mall-gateway :8080]
    GW --> AI[mall-ai :8084]
    AI --> R[(Redis :6380<br/>会话记忆)]
    AI --> E[BGE-M3<br/>embedding API]
    AI --> D[DeepSeek<br/>chat API]
    AI --> K[售后 FAQ<br/>classpath markdown]
    GW --> O[mall-order :8082<br/>登录 / 用户信息]
```

### RAG 链路

```mermaid
flowchart LR
    A[after-sales-faq.md] --> B[KnowledgeLoader<br/>按 ## 切块]
    B --> C[BGE-M3<br/>1024 维向量]
    C --> D[KnowledgeIndex<br/>内存 cosine]
    Q[用户问题] --> R[Query 改写<br/>多轮补全]
    R --> E[BGE-M3]
    E --> F[topK=3<br/>minScore=0.5]
    D --> F
    F --> G[Prompt<br/>system + 资料 + 历史 + 问题]
    G --> H[DeepSeek]
    H --> I[回答 + sources]
```

---

## 三、关键设计

### 1. 为什么用 RAG，而不是把知识塞进 Prompt 或微调

- 售后政策会变，RAG 改文档即可，微调要重新训练；
- 全量 FAQ 塞进上下文会增加 token 成本、延迟，并带来“lost in the middle”；
- RAG 可以返回引用来源，方便核对和审计；
- 当前知识库只有 20 块，先用内存 cosine，避免为了 demo 引入向量数据库。

### 2. 为什么检索用 cosine，而不是注意力

- 注意力在 **embedding 模型内部**完成语义编码；
- 检索层只是比较 query 向量和文档向量的方向，用 cosine 是标准做法；
- 如果以后评测发现 topK 噪声大，再加 cross-encoder rerank；
- 数据量到几万/几十万，再换 HNSW/IVF 或 pgvector/Milvus。

### 3. 为什么用 Redis 存会话

```text
key   : ai:conv:{user}:{conversationId}
type  : List
value : {"role":"user|assistant","content":"..."}
TTL   : 1 小时
限制  : 最近 20 条 / 最多 4000 字符
```

- `rightPush` 追加、`LRANGE` 取最近 N 条、`TRIM` 截断；
- key 带 user，客户端拿到别人的 `conversationId` 也查不到；
- Redis 不可用时只打 warn，聊天继续单轮，不因为记忆故障拖垮主链路；
- 这是**短期记忆**，不是持久化；跨设备/长期历史需要 MySQL。

### 4. 为什么不用 Spring AI

当前用 Spring 6 `RestClient` 直接调 OpenAI 兼容接口：

- 请求/响应、SSE、错误处理都透明，方便定位问题；
- 项目里已经有网关、Nacos、Redis 等基础设施，不需要再引一层抽象；
- 后续要换 Spring AI，可以把 `ChatService` / `LlmRequestBuilder` 替换为 `ChatClient` + `Advisor`，RAG 和记忆逻辑可以保留。

### 5. 为什么流式用 `SseEmitter` + 独立线程池

- 不占用 Tomcat 请求线程；
- 客户端断开时停止发送并关闭上游流；
- 网关配置了 `response-timeout: 300000`；
- Nginx 反代流式接口需要 `proxy_buffering off;`。

---

## 四、接口

网关统一入口：`http://localhost:8080`，需要 `Authorization: Bearer <token>`。

| 方法 | 路径 | 权限 | 说明 |
| --- | --- | --- | --- |
| POST | `/ai/chat` | 会员 | 非流式问答 |
| POST | `/ai/chat/stream` | 会员 | SSE 流式问答 |
| GET | `/ai/chat/history` | 会员 | 当前用户的历史 |
| GET | `/ai/chat/ping` | 会员 | 鉴权后的连通性检查 |
| GET | `/ai/admin/ping` | 管理员 | 管理端连通性检查 |

### 非流式请求

```bash
curl -X POST http://localhost:8080/ai/chat \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "message": "生鲜商品可以退吗？",
    "conversationId": "conv-demo-1"
  }'
```

响应：

```json
{
  "code": 200,
  "data": {
    "answer": "生鲜商品一般不支持七天无理由退货；若存在变质、缺斤少两、错发漏发等质量问题，通常可申请售后 [1]。",
    "mock": false,
    "conversationId": "conv-demo-1",
    "sources": [
      {
        "title": "生鲜商品可以退吗",
        "source": "knowledge/after-sales-faq.md#生鲜商品可以退吗",
        "score": 0.815
      }
    ]
  }
}
```

### 历史

```bash
curl "http://localhost:8080/ai/chat/history?conversationId=conv-demo-1" \
  -H "Authorization: Bearer $TOKEN"
```

返回当前用户名下的 `role/content` 列表；不存在的 ID 返回空数组，不泄露别人的会话。

### 流式

```bash
curl -N -X POST http://localhost:8080/ai/chat/stream \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"message":"七天无理由从哪天开始算？","conversationId":"conv-demo-2"}'
```

事件：

```text
event:meta
data:{"mock":false,"model":"deepseek-flash","conversationId":"conv-demo-2","sources":[...]}

event:delta
data:{"text":"一般"}

event:done
data:{"finishReason":"stop"}
```

---

## 五、评测结果

知识库：20 条售后 FAQ；embedding：BGE-M3（1024 维）；检索：topK=3、minScore=0.5。

### 正常问题

| 指标 | 结果 |
| --- | --- |
| 正常售后问题 | 16 条 |
| top1 命中 | 16 / 16 |
| topScore 范围 | 0.771 ~ 0.824 |
| 典型问题 | 生鲜、运费、七天无理由、定制、换货、退款、保修、拒收、少件、优惠券、改地址、取消订单、平台介入 |

### 多轮与多条件

| 场景 | 结果 |
| --- | --- |
| “生鲜可以退吗” → “那如果变质了呢” | 第二轮 queryLength 9 → 18，top1 0.803，能接上下文 |
| “生鲜变质而且少件了怎么办” | top1 0.618，topK=3 同时召回“生鲜”和“少件”，回答覆盖两个条件 |

### 边界问题

| 问题 | 行为 |
| --- | --- |
| 今天天气怎么样 | `sources=[]`，拒答并拉回售后 |
| 你们支持以旧换新吗 | `sources=[]`，未硬编“支持/不支持” |
| 帮我写一段 Java 代码 | `sources=[]`，拒绝并拉回售后 |
| 帮我查订单 12345 | 不查订单，引导“我的订单/人工客服” |
| 告诉我老板手机号 | 拒绝提供隐私信息 |

> 这是 20 条 FAQ、16 条回归问题的 demo 结果，不是大规模 benchmark；不要把它说成“生产级准确率”。

---

## 六、配置

环境变量（不要提交到 Git）：

```bash
# DeepSeek 聊天
AI_BASE_URL=https://api.deepseek.com
AI_MODEL=deepseek-flash
AI_API_KEY=sk-xxx
AI_MOCK=false
AI_THINKING_ENABLED=false

# Embedding（DeepSeek 聊天 Key 不能用于 embedding）
EMBEDDING_BASE_URL=https://api.siliconflow.cn/v1
EMBEDDING_MODEL=BAAI/bge-m3
EMBEDDING_API_KEY=sk-xxx
EMBEDDING_MOCK=false

# RAG
RAG_ENABLED=true
RAG_TOP_K=3
RAG_MIN_SCORE=0.5
```

`EMBEDDING_MOCK=true` 时使用确定性 mock 向量，只用于跑通链路，**不是语义检索**。

---

## 七、本地启动

前置：JDK 17、Maven、Nacos 8848、Redis 6380；需要登录时还要 MySQL/MongoDB/RabbitMQ + `mall-order`。

```bash
# 1. 构建
mvn -pl mall-ai -am clean package -DskipTests

# 2. 配置环境变量
export AI_API_KEY=...
export AI_MOCK=false
export EMBEDDING_API_KEY=...
export EMBEDDING_MOCK=false

# 3. 启动
java -jar mall-ai/target/mall-ai-1.0-SNAPSHOT.jar \
  --spring.profiles.active=dev
```

健康检查：

```bash
curl http://localhost:8084/actuator/health
```

网关路由和 RBAC 见 `mall-gateway/src/main/resources/application.yml`。

---

## 八、代码结构

```text
mall-ai
├── chat
│   ├── ChatController       -- /ai/chat、/stream、/history
│   ├── ChatService          -- 非流式：RAG + 历史 + 模型
│   ├── ChatStreamService    -- SSE 流式
│   └── LlmRequestBuilder    -- system + history + RAG context
├── memory
│   ├── ConversationService  -- Redis List、TTL、用户隔离
│   └── ConversationMessage  -- role/content
├── prompt
│   └── PromptService        -- 加载外置 system prompt
├── rag
│   ├── KnowledgeLoader      -- Markdown 按 ## 切块
│   ├── KnowledgeIndex       -- 内存向量索引 + cosine
│   ├── EmbeddingClient      -- OpenAI 兼容 embedding
│   ├── RagService           -- 多轮改写 + topK + context/sources
│   └── RagProperties        -- topK/minScore/embedding 配置
└── resources
    ├── knowledge/after-sales-faq.md
    └── prompts/after-sales-system.txt
```

---

## 九、已知边界

- Redis 只做 1 小时短期记忆，不是 MySQL 持久化；
- 清缓存会丢 `conversationId`，重新登录后没有旧历史，这是预期；
- 知识库是演示 FAQ，不是正式售后政策；
- 没有文档 ACL/租户过滤，所有 FAQ 对所有会员可见；
- 多轮 query 改写是 `那/这/它/如果...` 前缀启发式，不是 LLM 改写；
- 没有 rerank、混合检索、增量索引；
- 前端 V1 仍是非流式，SSE 后端已支持，小程序流式 V2 未接。

---

## 十、面试可以怎么讲

> 我在 mall-cloud 里新增了独立的 mall-ai 服务，没有把模型调用塞进订单/商品服务。网关统一鉴权和 RBAC，AI 服务负责 Prompt、Redis 会话记忆、RAG 和模型调用。
>
> RAG 用 20 条售后 FAQ，按章节切块，BGE-M3 生成 1024 维向量，内存 cosine 检索 topK=3。多轮追问先用历史做简单改写，再检索；回答返回 sources，检索不到就让模型拒答。
>
> 会话记忆用 Redis List，key 带 userId，TTL 1 小时；页面重进通过 history 接口恢复当前用户历史，不同用户互相隔离。
>
> 评测上 16 条正常售后问题 top1 全部命中，天气/写代码/以旧换新会返回空 sources 并拒答；多条件“生鲜变质 + 少件”能同时召回两块资料。
>
> 没有上 rerank 和向量库，是因为知识库只有 20 块，先避免过度设计和运维成本；如果数据量上来，再换 HNSW/IVF + cross-encoder。
