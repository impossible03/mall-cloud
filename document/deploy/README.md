# 服务器部署（4 个应用）

服务器实际运行方式：

```text
JDK 17        apt 安装，/usr/bin/java
应用          systemd 管理，java -jar 运行
基础设施      Docker 镜像，docker-compose-env.yml
Nginx         apt 安装，反代 /api/ 到 gateway
```

## 目录

```text
document/deploy/
├── systemd/
│   ├── mall-gateway.service
│   ├── mall-product.service
│   ├── mall-order.service
│   └── mall-ai.service
└── nginx/
    └── mall-admin.conf
```

## 1. 基础设施

```bash
cd document/docker
docker compose -f docker-compose-env.yml --env-file .env up -d
```

只启动 MySQL、Redis、Nacos、RabbitMQ、MongoDB、MinIO、Sentinel、Zipkin；
不启动 Elasticsearch（服务器不部署 mall-search）。

## 2. 构建并上传 jar

```bash
mvn clean package -DskipTests

scp mall-gateway/target/mall-gateway-1.0-SNAPSHOT.jar \
    mall-product/target/mall-product-1.0-SNAPSHOT.jar \
    mall-order/target/mall-order-1.0-SNAPSHOT.jar \
    mall-ai/target/mall-ai-1.0-SNAPSHOT.jar \
    deploy@<server>:/opt/app/jars/
```

## 3. 安装 systemd

```bash
sudo cp document/deploy/systemd/*.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now mall-gateway mall-product mall-order mall-ai
```

查看状态和日志：

```bash
systemctl status mall-gateway mall-product mall-order mall-ai
journalctl -u mall-order -f
tail -f /opt/app/jars/mall-order.log
```

更新 jar 后：

```bash
sudo systemctl restart mall-gateway mall-product mall-order mall-ai
```

## 4. Nginx

```bash
sudo cp document/deploy/nginx/mall-admin.conf /etc/nginx/conf.d/mall-admin.conf
sudo nginx -t
sudo systemctl reload nginx
```

前端静态目录：`/var/www/mall-admin`。

请求链路：

```text
浏览器 → Nginx :80
          ├─ /        → /var/www/mall-admin/index.html
          └─ /api/**  → 127.0.0.1:8080（gateway，剥掉 /api/）
```

## 5. 配置与密钥

systemd 单元使用：

```text
--spring.profiles.active=dev
```

服务器实际配置来自：

- `application-dev.yml`（敏感配置，已被 .gitignore 排除）；
- Nacos：`mall-gateway.yaml`、`mall-order.yaml` 等；
- 需要额外环境变量时，在 systemd unit 中加 `EnvironmentFile=`，不要把密码写进仓库。

### 内部接口签名

`mall-order` 和 `mall-product` 必须配置**同一个** secret：

```bash
INTERNAL_SIGN_ENABLED=true
INTERNAL_SIGN_SECRET=<random-long-secret>
INTERNAL_SIGN_ALLOWED_SKEW_MS=300000
```

可以放在 `/etc/mall/mall-common.env`，两个 unit 都加：

```ini
EnvironmentFile=/etc/mall/mall-common.env
```

启用后，所有 `/internal/**` 请求必须带：

```text
X-Internal-Timestamp
X-Internal-Signature
```

Feign 调用会自动加签名；外部绕过网关直连内部端口时会被 401 拒绝。

## 6. 注意

1. 四个服务默认只监听 `127.0.0.1`，由本机 Nginx / gateway 访问；
2. `Restart=on-failure` 的 unit 没有设置 `StartLimitIntervalSec=0`，连续启动失败会被 systemd 限流；
3. 日志用 `StandardOutput=append:` 直接写文件，建议配置 logrotate；
4. 不部署 `mall-search`，因此不需要 Elasticsearch；Nginx 也不转发 `/esProduct/**`。
