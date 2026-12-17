from pathlib import Path

root = Path(".")
services = ["api-gateway", "catalog", "enrollment", "payment-service", "achievement-service"]

settings_xml = """<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"
          xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
          xsi:schemaLocation="http://maven.apache.org/SETTINGS/1.0.0
                              https://maven.apache.org/xsd/settings-1.0.0.xsd">
    <mirrors>
        <mirror>
            <id>aliyunmaven</id>
            <mirrorOf>central</mirrorOf>
            <name>Aliyun Maven Central</name>
            <url>https://maven.aliyun.com/repository/public</url>
        </mirror>
    </mirrors>
</settings>
"""

dockerfile = """# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-17-alpine AS builder
WORKDIR /app
COPY settings.xml .
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -s settings.xml clean package -DskipTests

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
USER appuser
COPY --from=builder /app/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
"""

for svc in services:
    svc_dir = root / svc
    if not svc_dir.exists():
        print(f"SKIP: {svc_dir} нет")
        continue
    (svc_dir / "settings.xml").write_text(settings_xml, encoding="utf-8")
    (svc_dir / "Dockerfile").write_text(dockerfile, encoding="utf-8")
    print(f"OK: {svc}")