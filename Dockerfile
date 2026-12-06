# syntax=docker/dockerfile:1

# Geo stage: DB-IP Lite country and ASN files (CC BY 4.0) for the build month, read locally at runtime.
# DB-IP publishes no checksum list, so the files are checked for gzip integrity and their SHA-256 digests are
# written to SHA256SUMS. Pass DBIP_*_SHA256 to pin a digest; the build then fails on any other file.
FROM debian:bookworm-slim AS geo
ARG DBIP_MONTH=
ARG DBIP_COUNTRY_SHA256=
ARG DBIP_ASN_SHA256=
RUN apt-get update \
 && apt-get install -y --no-install-recommends ca-certificates curl \
 && rm -rf /var/lib/apt/lists/*
WORKDIR /geo
RUN set -eu; \
    month="${DBIP_MONTH:-$(date -u +%Y-%m)}"; \
    fetch() { \
      name="$1"; expected="$2"; \
      curl -fsSL "https://download.db-ip.com/free/dbip-${name}-lite-${month}.mmdb.gz" -o "${name}.mmdb.gz"; \
      gzip -t "${name}.mmdb.gz"; \
      if [ -n "${expected}" ]; then echo "${expected}  ${name}.mmdb.gz" | sha256sum -c -; fi; \
      gunzip "${name}.mmdb.gz"; \
    }; \
    fetch country "${DBIP_COUNTRY_SHA256}"; \
    fetch asn "${DBIP_ASN_SHA256}"; \
    mv country.mmdb dbip-country-lite.mmdb; \
    mv asn.mmdb dbip-asn-lite.mmdb; \
    sha256sum dbip-country-lite.mmdb dbip-asn-lite.mmdb > SHA256SUMS; \
    printf '%s\n' \
      "IP geolocation data: DB-IP Lite (https://db-ip.com), licensed under CC BY 4.0." \
      "Month: ${month}. Files: dbip-country-lite.mmdb, dbip-asn-lite.mmdb." \
      > ATTRIBUTION.txt

FROM eclipse-temurin:25-jre

RUN groupadd --gid 10001 lanius \
 && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin lanius

COPY app.jar /opt/lanius/app.jar
COPY --from=geo /geo /opt/lanius/geo

ENV LANIUS_GEO_COUNTRY_DB=/opt/lanius/geo/dbip-country-lite.mmdb \
    LANIUS_GEO_ASN_DB=/opt/lanius/geo/dbip-asn-lite.mmdb

# Writes nothing to disk; the JVM's temporary directory is /tmp, which the runtime mounts as tmpfs.
USER 10001:10001
EXPOSE 25565
# --add-exports lets CountingSelectorProvider reach the JDK's default selector provider (byte counting).
ENTRYPOINT ["java", "--add-exports=java.base/sun.nio.ch=ALL-UNNAMED", "-XX:MaxRAMPercentage=75", "-jar", "/opt/lanius/app.jar"]
