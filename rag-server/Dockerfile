# 仅运行时镜像：不在镜像内 Maven 打包。
# 请在宿主机先执行 package，再由 docker-compose 将 target/*.jar 挂载到 /app/app.jar。
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
