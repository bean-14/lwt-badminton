# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------
# 后端镜像（多阶段构建）
#   - 构建阶段：Maven + JDK 17，把三个模块打包成一个可执行 jar
#   - 运行阶段：只有 JRE + jar，体积小，且用非 root 用户运行
#
# 构建上下文是仓库根目录；通常不直接 docker build，而是通过
# `deploy/docker-compose.yml` 来构建和启动（见 deploy/DEPLOY.md）。
# ---------------------------------------------------------------------------

# ---------- 构建阶段 ----------
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /build

# .dockerignore 已排除 target/、.git、application-local.yml（本机数据库口令）等
COPY . .

# 用 BuildKit 缓存 Maven 本地仓库，重复构建时不必重新下载依赖
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -DskipTests clean package

# ---------- 运行阶段 ----------
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

ENV TZ=Asia/Shanghai \
    SPRING_PROFILES_ACTIVE=prod

# 用非 root 用户运行；/app/uploads 是本地头像存储目录（compose 会挂数据卷持久化）
RUN groupadd --system lwt \
    && useradd --system --gid lwt --home-dir /app --shell /usr/sbin/nologin lwt \
    && mkdir -p /app/uploads \
    && chown -R lwt:lwt /app

COPY --from=build --chown=lwt:lwt /build/lwt-server/target/lwt-server-0.0.1-SNAPSHOT.jar /app/app.jar

USER lwt
EXPOSE 8080

# -Duser.timezone 确保 Java 的 LocalDate/LocalTime.now() 使用北京时间
# （项目按“本地时间”判断今天/是否过期，容器默认 UTC 会差 8 小时）
ENTRYPOINT ["java", "-Duser.timezone=Asia/Shanghai", "-XX:MaxRAMPercentage=60.0", "-jar", "/app/app.jar"]
