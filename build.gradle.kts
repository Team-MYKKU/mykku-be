plugins {
    kotlin("jvm") version "2.3.21"
    kotlin("plugin.spring") version "2.3.21"
    id("org.springframework.boot") version "4.1.3"
    id("io.spring.dependency-management") version "1.1.7"
    kotlin("plugin.jpa") version "2.3.21"
    id("org.asciidoctor.jvm.convert") version "4.0.5"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

val asciidoctorExt: Configuration by configurations.creating

extra["groovy.version"] = "4.0.32"
extra["mysql.version"] = "9.7.0"

dependencyManagement {
    imports {
        mavenBom("io.rest-assured:rest-assured-bom:5.5.7")
    }
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    implementation("org.redisson:redisson:3.52.0")
    implementation("org.springframework.security:spring-security-crypto")
    implementation("com.google.firebase:firebase-admin:9.12.0") {
        // 9.12의 google-cloud-storage가 끌고 오는 Jackson 2 XML이 있으면 Spring이 Jackson 2 XML 컨버터를 MVC·RestClient에 등록해
        // Accept: application/xml 요청이 406 대신 XML로 응답한다. FCM만 쓰고 Storage는 쓰지 않으므로 뺀다.
        exclude(group = "com.fasterxml.jackson.dataformat", module = "jackson-dataformat-xml")
    }
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlin:kotlin-reflect")
    implementation("io.jsonwebtoken:jjwt-api:0.13.0")
    implementation("software.amazon.awssdk:s3:2.60.1")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-mysql")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.13.0")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.13.0")
    runtimeOnly("com.fasterxml.jackson.module:jackson-module-kotlin")
    runtimeOnly("com.fasterxml.jackson.datatype:jackson-datatype-jdk8")
    runtimeOnly("com.fasterxml.jackson.module:jackson-module-parameter-names")
    runtimeOnly("com.mysql:mysql-connector-j")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-webmvc-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.mockito.kotlin:mockito-kotlin:6.4.0")
    testImplementation("io.rest-assured:rest-assured:5.5.0")
    testImplementation("io.rest-assured:spring-mock-mvc:5.5.0")
    testImplementation("org.springframework.restdocs:spring-restdocs-mockmvc") {
        exclude(group = "jakarta.servlet", module = "jakarta.servlet-api")
    }
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    asciidoctorExt("org.springframework.restdocs:spring-restdocs-asciidoctor")
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict", "-Xannotation-default-target=first-only")
    }
}

allOpen {
    annotation("jakarta.persistence.Entity")
    annotation("jakarta.persistence.MappedSuperclass")
    annotation("jakarta.persistence.Embeddable")
}

val contractUpdate = gradle.startParameter.projectProperties["contract.update"] ?: "false"
val testForkSlots = 15
val defaultTestForks = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, testForkSlots / 2)
val testForks = if (contractUpdate.toBoolean()) {
    1
} else {
    providers.gradleProperty("testForks").map { parseTestForks(it) }.getOrElse(defaultTestForks)
}

fun parseTestForks(value: String): Int = requireNotNull(value.toIntOrNull()?.takeIf { it in 1..testForkSlots }) {
    "-PtestForks는 1~$testForkSlots 사이 정수여야 합니다(fork마다 Redis DB 1~$testForkSlots 중 하나를 씁니다): '$value'"
}

tasks.withType<Test> {
    useJUnitPlatform()
    maxParallelForks = testForks
    systemProperty("user.timezone", "Asia/Seoul")
    systemProperty("contract.update", contractUpdate)
    systemProperty("dbCleanerVerify", providers.gradleProperty("dbCleanerVerify").getOrElse("false"))
    outputs.dir("build/generated-snippets")
    inputs.files(fileTree("mykku-be-config/templates"))
        .withPropertyName("adminTemplates")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    // ErrorCodeRegistryTest가 텍스트로 읽는다. 문서나 주석만 바뀌어도 테스트가 다시 돈다
    inputs.file("docs/ERROR_CODES.md")
        .withPropertyName("errorCodesDoc")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file("docker-compose.dev.yml")
        .withPropertyName("devComposeFile")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(fileTree("src/main/kotlin"))
        .withPropertyName("mainKotlinSources")
        .withPathSensitivity(PathSensitivity.RELATIVE)

    jvmArgs(
        "-XX:+UseParallelGC",
        "-Xmx1g",
        "-Xms512m"
    )

    testLogging {
        events(org.gradle.api.tasks.testing.logging.TestLogEvent.FAILED)
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    addTestListener(FailedForkClassOrder(logger))
}

class FailedForkClassOrder(private val logger: Logger) : TestListener {

    private val classesByFork = mutableMapOf<String, MutableList<String>>()

    override fun beforeSuite(suite: TestDescriptor) {
        val fork = suite.parent?.name?.takeIf { it.startsWith(FORK_PREFIX) } ?: return
        suite.className?.let { classesByFork.getOrPut(fork) { mutableListOf() }.add(it) }
    }

    override fun afterSuite(suite: TestDescriptor, result: TestResult) {
        if (suite.name.startsWith(FORK_PREFIX) && result.failedTestCount > 0) {
            val classes = classesByFork[suite.name].orEmpty()
            logger.lifecycle("${suite.name} 실패 ${result.failedTestCount}건, 이 fork의 클래스 순서: $classes")
        }
    }

    override fun beforeTest(testDescriptor: TestDescriptor) {}

    override fun afterTest(testDescriptor: TestDescriptor, result: TestResult) {}

    private companion object {
        const val FORK_PREFIX = "Gradle Test Executor"
    }
}

val osivOffOnlyTests = listOf("com.example.mykku.config.OpenEntityManagerInViewOffRunTest")

val osivOnWiringTests = listOf(
    "com.example.mykku.config.OpenEntityManagerInViewChainTest",
    "com.example.mykku.config.OpenEntityManagerInViewConfigTest",
    "com.example.mykku.email.adapter.input.web.TemporaryPasswordOsivBoundSaveTest"
)

tasks.test {
    filter {
        osivOffOnlyTests.forEach { excludeTestsMatching(it) }
    }
}

val osivOffTest by tasks.registering(Test::class) {
    description = "spring.jpa.open-in-view=false로 전체 테스트를 한 번 더 돌리는 ARCH-02 증거 실행이다. " +
        "check·build·asciidoctor와 무관하고 build/generated-snippets·build/contract-actual을 덮어쓴다. " +
        "끔 실행 뒤 다음 기본 test는 다시 돌고, 끔 실행을 다시 할 때는 --rerun을 붙인다. " +
        "-Pcontract.update=true와 함께 불러도 끔 실행은 골든을 비교만 한다"
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    systemProperty("spring.jpa.open-in-view", "false")
    systemProperty("contract.update", "false")
    systemProperty("osivOffTest", "true")
    filter {
        osivOnWiringTests.forEach { excludeTestsMatching(it) }
    }
    mustRunAfter(tasks.test, tasks.asciidoctor)
}

tasks.asciidoctor {
    dependsOn(tasks.test)
    configurations(asciidoctorExt.name)
    inputs.dir(layout.buildDirectory.dir("generated-snippets"))
    baseDirFollowsSourceFile()
    sources {
        include("index.adoc")
    }
}

asciidoctorj {
    setVersion("3.0.0")
    fatalWarnings(missingIncludes())
    fatalWarnings(Regex("Snippet .+ not found").toPattern())
    fatalWarnings(Regex("No snippets were found for operation").toPattern())
}

// firebase/는 CD가 키 파일을 쓰는 자리라 디렉터리만 추적한다. 자리 표시 파일은 JAR에 넣지 않는다
tasks.processResources {
    exclude("firebase/.gitkeep")
}

tasks.bootJar {
    from(tasks.asciidoctor) {
        into("static/docs")
    }
    from("mykku-be-config/templates") {
        into("templates")
    }
}
