plugins {
  id("org.jetbrains.kotlin.jvm") version "2.5.0"
  id("org.jetbrains.kotlin.plugin.allopen") version "2.5.0"
  id("com.google.devtools.ksp") version "2.3.16"
  id("com.gradleup.shadow") version "9.6.1"
  id("io.micronaut.application") version "5.1.0"
  id("io.micronaut.aot") version "5.1.0"
  id("dev.detekt") version "2.0.0-alpha.8"
}

version = "0.1"
group = "com.leeturner.callback_logger"

val kotlinVersion = providers.gradleProperty("kotlinVersion").get()

repositories {
  maven("https://s01.oss.sonatype.org/content/repositories/snapshots/") {
    mavenContent { snapshotsOnly() }
  }
  mavenCentral()
}

dependencies {
  // Pulled in transitively by micronaut-views-thymeleaf at 3.1.5, which is vulnerable
  constraints { implementation("org.thymeleaf:thymeleaf:3.1.7.RELEASE") }

  ksp("io.micronaut.serde:micronaut-serde-processor")
  implementation("io.micronaut.serde:micronaut-serde-jackson")
  implementation("io.micronaut.kotlin:micronaut-kotlin-extension-functions")
  implementation("io.micronaut.kotlin:micronaut-kotlin-runtime")
  implementation("io.micronaut.reactor:micronaut-reactor")
  implementation("io.micronaut.views:micronaut-views-thymeleaf")
  implementation("jakarta.annotation:jakarta.annotation-api")
  implementation("org.jetbrains.kotlin:kotlin-reflect:${kotlinVersion}")
  implementation("org.jetbrains.kotlin:kotlin-stdlib-jdk8:${kotlinVersion}")
  runtimeOnly("ch.qos.logback:logback-classic")
  implementation("io.arrow-kt:arrow-core:2.4.0")
  implementation("org.wiremock:wiremock-core:4.0.0-beta.46")
  implementation("org.wiremock:wiremock-jetty:4.0.0-beta.46")
  // WireMock 4 fails to start without an HttpClientFactory on the classpath
  implementation("org.wiremock:wiremock-httpclient-apache5:4.0.0-beta.46")

  testImplementation(platform("org.junit:junit-bom:6.1.3"))
  testImplementation("org.junit.jupiter:junit-jupiter")
  testImplementation("io.strikt:strikt-core:0.35.1")
  testImplementation("io.strikt:strikt-arrow:0.35.1")
  testImplementation("com.tngtech.archunit:archunit:1.5.1")
  testImplementation("io.micronaut.test:micronaut-test-rest-assured")

  // Each release is built for one detekt version: bump it with detekt
  detektPlugins("io.github.leeturner:arrow-detekt-rules:0.4.0")

  // detekt bundles the Kotlin analysis API, which pulls in old Guava and OpenTelemetry; keep them past the open advisories.
  // Constraints, not platforms: any dependency on "detekt" replaces the detekt-cli it adds by default
  constraints {
    add("detekt", "com.google.guava:guava:33.8.0-jre")
    add("detekt", "io.opentelemetry:opentelemetry-api:1.69.1")
  }
}

// The analysis API also pulls in org.lz4:lz4-java, which is abandoned with open advisories; its fixes ship in the at.yawk.lz4 fork
configurations.configureEach {
  resolutionStrategy.dependencySubstitution {
    substitute(module("org.lz4:lz4-java")).using(module("at.yawk.lz4:lz4-java:1.16.0"))
  }
}

application { mainClass.set("com.leeturner.callback_logger.ApplicationKt") }

java {
  sourceCompatibility = JavaVersion.toVersion("25")
  targetCompatibility = JavaVersion.toVersion("25")
}

kotlin { jvmToolchain { languageVersion.set(JavaLanguageVersion.of(25)) } }

detekt {
  config.setFrom(file("config/detekt/detekt.yml"))
  buildUponDefaultConfig = true
}

// Plain `detekt` skips every rule that needs type resolution, such as ForbiddenMethodCall and IgnoredReturnValue
tasks.check { dependsOn(tasks.detektMain, tasks.detektTest) }

graalvmNative.toolchainDetection.set(false)

micronaut {
  runtime("netty")
  testRuntime("junit5")
  processing {
    incremental(true)
    annotations("com.leeturner.callback_logger.*")
  }
  aot {
    // Please review carefully the optimizations enabled below
    // Check https://micronaut-projects.github.io/micronaut-aot/latest/guide/ for more details
    optimizeServiceLoading.set(false)
    convertYamlToJava.set(false)
    precomputeOperations.set(true)
    cacheEnvironment.set(true)
    optimizeClassLoading.set(true)
    deduceEnvironment.set(true)
    optimizeNetty.set(true)
  }
}

tasks.named<io.micronaut.gradle.docker.MicronautDockerfile>("dockerfile") {
  baseImage("eclipse-temurin:25-jre")
  // 7070 serves the inbox, 7071 is where WireMock receives callbacks
  exportPorts(7070, 7071)
}


tasks.named<io.micronaut.gradle.docker.NativeImageDockerfile>("dockerfileNative") {
  jdkVersion.set("25")
}
