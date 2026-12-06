# The Android build for MailPilot Glance, so nothing has to be installed on Windows:
# JDK 17, the Android command-line tools, platform 36 and build-tools 36, and Gradle 8.14.1
# (only used once, to write the wrapper; builds run ./gradlew).
#
#   docker build -t glance-android android/docker
#   android/build.ps1 test        (see there)
FROM eclipse-temurin:17-jdk-jammy

ARG CMDLINE_TOOLS=13114758
ARG GRADLE=8.14.1
ENV ANDROID_HOME=/opt/android-sdk \
    ANDROID_SDK_ROOT=/opt/android-sdk \
    GRADLE_OPTS=-Dorg.gradle.daemon=false
ENV PATH=${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:/opt/gradle/bin:${PATH}

RUN apt-get update \
 && apt-get install -y --no-install-recommends unzip curl git rsync fontconfig fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/* \
 && mkdir -p ${ANDROID_HOME}/cmdline-tools \
 && curl -fsSL -o /tmp/tools.zip https://dl.google.com/android/repository/commandlinetools-linux-${CMDLINE_TOOLS}_latest.zip \
 && unzip -q /tmp/tools.zip -d ${ANDROID_HOME}/cmdline-tools \
 && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
 && rm /tmp/tools.zip \
 && yes | sdkmanager --licenses > /dev/null \
 && sdkmanager --install "platforms;android-36" "build-tools;36.0.0" "platform-tools" > /dev/null \
 && curl -fsSL -o /tmp/gradle.zip https://services.gradle.org/distributions/gradle-${GRADLE}-bin.zip \
 && unzip -q /tmp/gradle.zip -d /opt && mv /opt/gradle-${GRADLE} /opt/gradle && rm /tmp/gradle.zip

COPY build.sh /usr/local/bin/glance-build
RUN chmod +x /usr/local/bin/glance-build
WORKDIR /work
