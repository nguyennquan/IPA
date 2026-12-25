plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(project(":core"))
    // Chỉ dùng API Java org.opencv.*; trên Android, thư viện native do org.opencv:opencv cung cấp trong :app.
    compileOnly(libs.opencv.jvm)
    testImplementation(libs.opencv.jvm)
    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    maxParallelForks = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 3)
    // Thư mục asset đã giải nén từ game, CHỈ có trên máy phân tích. Không có thì các test đó tự bỏ qua (SKIPPED).
    System.getenv("RR2_ASSETS_DIR")?.let { environment("RR2_ASSETS_DIR", it) }
}

// Test tích hợp chạy trọn đường nhận diện trên ảnh ghép; tách khỏi unit test để CI báo riêng từng nhóm.
tasks.test { filter { excludeTestsMatching("*IntegrationTest") } }
val integrationTest by tasks.registering(Test::class) {
    group = LifecycleBasePlugin.VERIFICATION_GROUP
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    filter { includeTestsMatching("*IntegrationTest") }
}
tasks.check { dependsOn(integrationTest) }
