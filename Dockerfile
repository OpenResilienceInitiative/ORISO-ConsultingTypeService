FROM eclipse-temurin:21-jre-noble@sha256:db4cf61361c5cea7f09b6bbfecfc909f5be488e00f8fb03a17c4426df1e05a25
# The base includes the glibc fix for CVE-2026-136270. Noble's two shadow
# packages still need the security update for CVE-2026-150246.
RUN apt-get -o Acquire::Retries=0 -o APT::Update::Error-Mode=any update \
    && DEBIAN_FRONTEND=noninteractive apt-get -o Acquire::Retries=0 install -y --no-install-recommends --only-upgrade login passwd \
    && dpkg --compare-versions "$(dpkg-query -W -f='${Version}' passwd)" ge 1:4.13+dfsg1-4ubuntu3.4 \
    && dpkg --compare-versions "$(dpkg-query -W -f='${Version}' login)" ge 1:4.13+dfsg1-4ubuntu3.4 \
    && rm -rf /var/lib/apt/lists/*
VOLUME ["/tmp","/log"]
EXPOSE 8083
ARG JAR_FILE
COPY ./target/ConsultingTypeService.jar app.jar
ENTRYPOINT ["java","-Djava.security.egd=file:/dev/./urandom","-XX:MaxRAMPercentage=75","-jar","/app.jar"]
