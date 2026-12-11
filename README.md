# mall-cloud

> 电商系统 **mall** 的**微服务化改造**版本：在保留原有业务功能的前提下，把它从
> 「单体 + Spring Boot 2.7 + JDK 8」改造成「Spring Boot 3 + Spring Cloud 2025 微服务」，
> 并完成**垂直拆库**与**微服务治理**。
>
> 原项目：[macrozheng/mall](https://github.com/macrozheng/mall)（本仓库在其基础上改造）
>
> 2026-11 新增 **`mall-ai` AI 售后助手**：DeepSeek + BGE-M3 + Redis 的 RAG 问答、多轮会话与用户级历史隔离。
>
> 详细设计、接口、评测和启动方式见 **[mall-ai/README.md](mall-ai/README.md)**。

---

## 一、改造了什么

| 阶段         | 内容                                                                                  | 关键产出                        |
| ------------ | ------------------------------------------------------------------------------------- | ------------------------------- |
| ① 单体升级   | Spring Boot 2.7 → **3.5.14**、javax → jakarta、jjwt 0.9 → 0.12.6、Elasticsearch 7 → 8 | 编译 / 启动 / 下单链路全通过    |
| ② 服务拆分   | 单体 12 个模块 → **8 个模块**（3 公共 + 5 服务）                                      | 网关统一鉴权 + 前后台 RBAC 隔离 |
| ③ 垂直拆库   | 单库 `mall` → **`mall_product` + `mall_order`**，跨库 JOIN 改 **Feign 批量调用**      | 防超卖并发压测通过              |
| ④ 微服务治理 | 链路追踪 / 限流熔断降级 / 配置中心动态刷新                                            | 三件套全部实测生效              |
| ⑤ 前端对接   | 前台商城（uni-app）+ 后台管理（Vue2）接入网关                                         | 修复 4 处接口契约漂移           |
| ⑥ AI 应用    | 新增 `mall-ai`：RAG 售后问答 / 多轮记忆 / 用户隔离 / SSE                              | 16 条回归问题 top1 全中         |

---

## 二、项目结构

```lua
mall-cloud
├── mall-common-core   -- 通用（无 web 依赖）：结果封装 / 异常 / Redis / JWT（WebFlux 网关也能依赖）
├── mall-common-web    -- 通用（Servlet 栈）：Web 日志切面 / 请求工具 / 全局异常处理
├── mall-mbg           -- MyBatis Generator 生成的实体与 Mapper
├── mall-gateway       -- ① 网关（8080）：路由 + JWT 验签 + RBAC 动态鉴权 + 跨域 + 网关限流
├── mall-product       -- ② 商品服务（8081）：商品 / 品牌 / 分类 / 促销 / 首页聚合 / 文件上传
├── mall-order         -- ③ 订单服务（8082）：订单 / 购物车 / 库存 / 会员 / 支付 / MQ / RBAC 数据维护
├── mall-search        -- ④ 搜索服务（8083）：基于 Elasticsearch 8 + IK 中文分词的检索
├── mall-ai            -- ⑤ AI 服务（8084）：RAG 售后问答 / 多轮记忆 / SSE
└── document           -- SQL 脚本 / Docker Compose / 接口集合 / 架构图
```

---

## 三、服务与端口

| 服务           | 端口 | 职责                                         | 使用哪个库             |
| -------------- | ---- | -------------------------------------------- | ---------------------- |
| `mall-gateway` | 8080 | 统一入口：路由、鉴权、限流、跨域             | —                      |
| `mall-product` | 8081 | 商品域（Pms / Sms / Cms + 首页聚合）         | `mall_product`         |
| `mall-order`   | 8082 | 订单域（订单 / 购物车 / 库存 / 会员 / 支付） | `mall_order`           |
| `mall-search`  | 8083 | Elasticsearch 商品检索（本地可选）           | `mall_product`（只读） |
| `mall-ai`      | 8084 | AI 售后助手：RAG / 多轮记忆 / SSE            | Redis（会话）           |

> **服务器实际只部署 4 个应用**：`mall-gateway`、`mall-product`、`mall-order`、`mall-ai`。  
> `mall-search` 保留用于本地 ES 检索，不进入服务器 compose；对应地，服务器也不需要 Elasticsearch。

**调用关系**：前端 → 网关（8080）→ 各服务；`mall-order` → `mall-product` 走 **Feign 内部接口**
（`/internal/**`，网关不暴露该前缀，外部访问天然 404）；`mall-ai` → DeepSeek / BGE-M3 走外网 API。

---

## 四、版本矩阵

> ★ **这几项必须成套**：Spring Boot / Spring Cloud / Spring Cloud Alibaba / Nacos Server 版本混搭，
> 最典型的后果是**配置中心静默失效**（不报错、但配置不生效）。

| 组件                                  | 版本                         |
| ------------------------------------- | ---------------------------- |
| JDK                                   | 17                           |
| Spring Boot                           | 3.5.14                       |
| Spring Cloud                          | 2025.0.2                     |
| Spring Cloud Alibaba                  | 2025.0.0.0                   |
| Nacos Server                          | 3.0.3                        |
| Spring Data Elasticsearch / ES Server | 8.x / 8.18.8（必须同为 8.x） |

---

## 五、中间件（本地开发环境）

`document/docker/docker-compose-dev.yml` 一键起全套（**端口刻意错开**，避免和机器上已有环境冲突）：

| 中间件             | 版本   | 端口               | 用途                                                        |
| ------------------ | ------ | ------------------ | ----------------------------------------------------------- |
| MySQL              | 5.7    | 3308               | 业务库（`mall_product` / `mall_order`）                     |
| Redis              | 7.4.11 | 6380               | 缓存 / 库存预扣 / 下单幂等令牌 / RBAC 权限缓存              |
| Nacos              | v3.0.3 | 8848 · 9848 · 8849 | 注册中心 + 配置中心                                         |
| RabbitMQ           | 3.10.5 | 5673 · 15673       | 订单超时自动取消（延迟队列）                                |
| MongoDB            | latest | 27018              | 会员收藏 / 浏览记录 / 品牌关注                              |
| MinIO              | latest | 9001 · 9002        | 对象存储                                                    |
| Elasticsearch      | 8.18.8 | 9201               | 商品检索（**需另装 IK 中文分词插件**，命令见 compose 注释） |
| Zipkin             | 3      | 9411               | 链路追踪服务端                                              |
| Sentinel Dashboard | 1.8.8  | 8858               | 限流 / 熔断控制台                                           |

> ★ **Redis 不按服务拆库**：`ums:rbac:*` 是「order 写、gateway 读」的**跨服务共享数据**，
> 拆库会导致后台接口全部 403；改用「同一个库 + key 前缀逻辑隔离」。

---

## 六、快速启动

```powershell
# 1) 起中间件
cd document/docker
docker compose -f docker-compose-dev.yml up -d

# 2) 构建（★ 改过 POM / 依赖图时务必带 clean —— 增量编译会给出"假绿"）
cd ../..
mvn clean install -DskipTests

# 3) 启动服务（建议串行，避免并行启动时 target 互踩）
mvn -pl mall-gateway spring-boot:run   # 8080
mvn -pl mall-product spring-boot:run   # 8081
mvn -pl mall-order   spring-boot:run   # 8082
mvn -pl mall-search  spring-boot:run   # 8083
mvn -pl mall-ai      spring-boot:run   # 8084（需先配置 AI/Embedding 环境变量）
```

**接口文档**：直连各服务查看，如 `http://localhost:8081/swagger-ui/index.html`。

### 服务器部署（4 个应用）

服务器使用 **JDK 17 + systemd + jar**，不是应用容器。

```bash
# 1) 基础设施：MySQL / Redis / Nacos / RabbitMQ / MongoDB / MinIO
cd document/docker
docker compose -f docker-compose-env.yml up -d

# 2) 构建 jar 并上传到 /opt/app/jars
cd ../..
mvn clean package -DskipTests

# 3) 安装/更新 systemd 单元
sudo cp document/deploy/systemd/*.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now mall-gateway mall-product mall-order mall-ai
```

- 四个 systemd 单元在 `document/deploy/systemd/`；
- Nginx `server {}` 片段在 `document/deploy/nginx/mall-admin.conf`；
- `docker-compose-env.yml` 只负责基础设施，不包含 Elasticsearch/Logstash/Kibana；
- `mall-search` 只在本地需要 ES 检索时启动，不属于服务器 4 服务。

---

## 七、关键设计（面试常聊的点）

1. **鉴权上移到网关**：各业务服务内**不再有 Spring Security**；网关验签后通过
   `X-User-Name` / `X-User-Type` 头把身份传给下游。
2. **前后台 RBAC 隔离**：后台接口走动态资源表（`ums_resource`），前台会员走
   **正向允许清单**（`member-allowed-urls`）——「将来新增的后台接口」默认对会员拒绝，
   避免负面清单「漏登记一项就漏一个洞」。
3. **网关白名单必须精确到接口**：粗通配会连后台管理接口一起放行（`/product/list` / `/brand/delete/**` 都被放行过）。
4. **垂直拆库按「事务边界 / 写操作归属」切**，不是按表名前缀；跨库 JOIN 改成**按批量设计的
   Feign 接口** + 应用层组装（防 N+1）。
5. **内部接口约定**：`/internal/**` 不进网关路由 → 外部天然 404；返回裸实体、不包 `CommonResult`。
6. **下单幂等**：进入确认页时后端下发 `orderToken`，提交订单回传校验（Redis `setIfAbsent` 抢锁）。
7. **库存防超卖**：Redis 预扣 + Lua 脚本 + 失败统一回补（已做并发压测验证）。
8. **可观测性**：Micrometer Tracing + Zipkin 打通 `gateway → order → product` 全链路，traceId 落日志。
9. **限流熔断**：网关按**路由**限流（Sentinel），阈值放在 Nacos，可**不重启动态调整**；
   Feign 调用配了 fallback 降级（读返回空集合 / 写抛异常）。
10. **跨服务数据一致性**：拆库后真正的「跨服务写」只有两处（领券 / 保存商品）。低频的领券走
    **本地消息表（Outbox）**：消息与业务数据同事务落库 → 提交后异步投递 → 定时任务兜底重试，
    消费端按 `request_id` 幂等去重；**只有业务明确失败（券已领完）才补偿，技术失败一律重试**。
11. **AI 应用层**：`mall-ai` 不训练模型，也不把模型调用塞进订单/商品服务；它在网关后面做
    Prompt 外置、Redis 会话记忆、RAG 检索、引用来源和降级。知识库只有 20 块，先用内存 cosine，
    不引入向量库；Redis 只做 1 小时短期记忆，跨设备/长期历史留给 MySQL。

---

## 八、前端工程

前端**不在本仓库**（各自独立仓库，位于 `mall-cloud` 同级目录）：

| 工程             | 技术                                         | 端口 | 启动方式                       |
| ---------------- | -------------------------------------------- | ---- | ------------------------------ |
| `mall-admin-web` | Vue2 + Element UI                            | 8090 | `npm install && npm run dev`   |
| `mall-app-web`   | uni-app（HBuilderX 工程，无 `package.json`） | 8060 | HBuilderX → 运行到浏览器（H5） |

> 两者都通过网关 `http://localhost:8080` 访问后端，鉴权头为 `Authorization: Bearer <token>`。

---

## 九、项目文档

改造过程与踩坑记录都在 `笔记/`（未纳入版本控制）：

- **改造方案**：`笔记/mall学习笔记/微服务拆分/微服务拆分改造方案.md`
- **实施日志**：`笔记/mall学习笔记/微服务拆分/微服务拆分实施日志.md`
  —— 每步做了什么、为什么这么做、踩了什么坑、怎么验证的，含 38 条教训与完整待办清单。
- **mall-ai 设计/接口/评测**：[`mall-ai/README.md`](mall-ai/README.md)

---

## 许可证与致谢

本项目基于 [macrozheng/mall](https://github.com/macrozheng/mall) 改造，遵循原项目的 [Apache License 2.0](LICENSE)。

Copyright (c) 2018-2026 macrozheng
