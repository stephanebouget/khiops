FROM eclipse-temurin:11-jdk-jammy

RUN apt-get update \
    && DEBIAN_FRONTEND=noninteractive apt-get install --no-install-recommends -y \
        build-essential \
        cmake \
        git \
        maven \
        ninja-build \
        openbox \
        python3 \
        wmctrl \
        x11-utils \
        xvfb \
        fontconfig \
        fonts-dejavu-core \
        libxext6 \
        libxi6 \
        libxrender1 \
        libxtst6 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace
