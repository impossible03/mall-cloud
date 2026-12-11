# mall-cloud 通用运行镜像
# 构建时把任意服务的 Spring Boot fat jar 传进来：
#   docker build --build-arg JAR_FILE=mall-gateway/target/mall-gateway-1.0-SNAPSHOT.jar -t mall/mall-gateway:1.0-SNAPSHOT .
FROM eclipse-temurin:17-jre

ARG JAR_FILE
WORKDIR /app
COPY ${JAR_FILE} app.jar

# 具体端口由各服务 application.yml 决定：gateway 8080 / product 8081 / order 8082 / ai 8084
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
