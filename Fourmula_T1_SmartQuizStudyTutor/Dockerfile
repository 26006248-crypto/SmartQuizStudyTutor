# SmartQuiz - UM Learning Hub, for Render (or any Docker host).
# Build:  docker build -t smartquiz .
# Run:    docker run --rm -p 8080:10000 -e PORT=10000 smartquiz   ->  http://localhost:8080/

# ---- 1. compile the Java sources (JDK only, no external libraries)
FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY src ./src
RUN find src -name '*.java' > sources.txt \
 && javac -encoding UTF-8 -d /out/classes @sources.txt

# ---- 2. small runtime image: compiled classes + the web frontend
FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /out/classes ./classes
COPY web ./web

# Run as a normal user. /var/data holds the .txt data files; on the first start the
# server creates them with demo data. config.txt is NOT in the image, so live AI is off.
RUN useradd --system --uid 10001 --home-dir /app smartquiz \
 && mkdir -p /var/data \
 && chown smartquiz /var/data
USER smartquiz

# Render sets PORT (10000 by default); --port=env reads it.
ENV PORT=10000
EXPOSE 10000

CMD ["java", "-XX:MaxRAMPercentage=75", "-cp", "/app/classes", \
     "smartquizstudytutor.SmartQuizStudyTutor", "--server", \
     "--host=0.0.0.0", "--port=env", \
     "--data=/var/data", "--config=/app/config.txt", "--web=/app/web"]
