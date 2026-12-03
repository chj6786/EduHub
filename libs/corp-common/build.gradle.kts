plugins {
    `java-library`
    // backend와 같은 버전·설정으로 포맷을 맞춘다.
    id("com.diffplug.spotless") version "6.13.0"
}

group = "com.example.corp"
version = "1.0.0"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(8)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    // 사용하는 쪽(Spring Boot 2.7 앱)이 런타임 의존성을 제공한다. 그래서 compileOnly다.
    compileOnly(platform("org.springframework.boot:spring-boot-dependencies:2.7.18"))
    compileOnly("org.springframework:spring-web")
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("org.springframework.security:spring-security-oauth2-jose")
    compileOnly("org.springframework.boot:spring-boot-autoconfigure")
    compileOnly("javax.servlet:javax.servlet-api")
    compileOnly("org.slf4j:slf4j-api")

    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:2.7.18"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework:spring-webmvc")
    testImplementation("org.springframework.security:spring-security-oauth2-jose")
    testImplementation("org.springframework.security:spring-security-oauth2-resource-server")
    testImplementation("javax.servlet:javax.servlet-api")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
}

tasks.withType<Test> {
    useJUnitPlatform()
    jvmArgs("-Dfile.encoding=UTF-8")
}

spotless {
    java {
        googleJavaFormat("1.7")
        removeUnusedImports()
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint()
    }
}
