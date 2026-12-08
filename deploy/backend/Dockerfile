# 精简运行镜像：只拷贝本地打好的 jar，不在服务器上跑 Maven
# 构建上下文 = /opt/growth/backend，需包含 app.jar
FROM eclipse-temurin:17-jre

# 只为一个 curl（容器健康检查用），走阿里云镜像源
RUN sed -i 's|http://archive.ubuntu.com|http://mirrors.aliyun.com|g; s|http://security.ubuntu.com|http://mirrors.aliyun.com|g' /etc/apt/sources.list 2>/dev/null || true; \
    apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY app.jar /app/app.jar

ENV TZ=Asia/Shanghai \
    FILE_DIR=/data/files \
    EXPORT_DIR=/data/export

VOLUME ["/data"]
EXPOSE 8080

# 堆参数以 compose 的 JAVA_TOOL_OPTIONS 为准；这里只兜底
ENTRYPOINT ["java", "-XX:+UseG1GC", "-jar", "/app/app.jar"]
