FROM eclipse-temurin:17-jdk AS build
WORKDIR /build
COPY minitai/src/ ./src/
RUN javac --release 17 -encoding UTF-8 -d out -sourcepath src src/minitai/server/AppServer.java

FROM eclipse-temurin:17-jre
RUN mkdir /app && chown 10001:10001 /app
WORKDIR /app
COPY --from=build /build/out/ /opt/minitai/classes/
COPY minitai/frontend/ ./frontend/
COPY minitai/demo/ ./demo/
# the New meeting page's "Download the extension" link zips this folder
COPY minitai/chrome-extension/ ./chrome-extension/
USER 10001:10001
EXPOSE 10000
CMD ["java", "-cp", "/opt/minitai/classes", "minitai.server.AppServer"]
