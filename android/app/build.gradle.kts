plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    jacoco
}

android {
    namespace = "org.openkiosk"
    compileSdk = 36

    defaultConfig {
        applicationId = providers.gradleProperty("openkiosk.applicationId").get()
        // Android 8.1: the oldest platform the reference wall panel runs.
        minSdk = 27
        targetSdk = 36
        // Release builds set these from the git tag; see .github/workflows/release.yml.
        versionCode = providers.gradleProperty("openkiosk.versionCode").getOrElse("1").toInt()
        versionName = providers.gradleProperty("openkiosk.versionName").getOrElse("0.1.0")
    }

    // The signing key never lives in the repository. CI passes it in through
    // environment variables backed by GitHub Actions secrets; without them a
    // release build is produced unsigned.
    val keystorePath = System.getenv("OPEN_KIOSK_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("OPEN_KIOSK_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("OPEN_KIOSK_KEY_ALIAS")
                keyPassword = System.getenv("OPEN_KIOSK_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    // A dependency list only Google can read. F-Droid rejects APKs that carry
    // it; the App Bundle for Google Play keeps it.
    dependenciesInfo {
        includeInApk = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions.unitTests.isIncludeAndroidResources = true
    lint {
        abortOnError = true
        warningsAsErrors = true
        // "A newer version exists" checks change with the calendar, not the
        // code. Report them without failing the build.
        informational += setOf("OldTargetApi", "GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    // Android's org.json is a stub on the JVM; tests need the real thing.
    testImplementation("org.json:json:20240303")
}

jacoco {
    toolVersion = "0.8.13"
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
    extensions.configure<org.gradle.testing.jacoco.plugins.JacocoTaskExtension> {
        isEnabled = providers.gradleProperty("sonarCoverage").isPresent
        // Robolectric's sandbox defines application classes without a code source.
        isIncludeNoLocationClasses = true
        includes = listOf("org.openkiosk.*")
        excludes = listOf("jdk.internal.*")
    }
}

tasks.register<JacocoReport>("sonarCoverageReport") {
    dependsOn("testDebugUnitTest")
    classDirectories.setFrom(
        layout.buildDirectory.dir("tmp/kotlin-classes/debug"),
        layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")
    )
    sourceDirectories.setFrom(files("src/main/java", "src/main/kotlin"))
    executionData.setFrom(layout.buildDirectory.file("jacoco/testDebugUnitTest.exec"))
    reports {
        xml.required.set(true)
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/sonarCoverageReport.xml"))
        html.required.set(false)
    }
}
