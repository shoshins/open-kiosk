plugins {
    id("org.sonarqube") version "7.6.0.18749"
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.2.21" apply false
}

sonar {
    properties {
        property("sonar.projectKey", "shoshins_open-kiosk")
        property("sonar.organization", "shoshins")
        property("sonar.host.url", "https://sonarcloud.io")
    }
}
