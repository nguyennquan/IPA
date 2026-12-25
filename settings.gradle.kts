pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "RR2AutoFarmer"

include(":core")   // logic thuần Kotlin/JVM: state machine, validator, battle, reward, safety, recovery
include(":vision") // nhận diện ảnh OpenCV, đọc số, đọc asset từ game đã cài
include(":app")    // tầng Android: capture, accessibility, overlay, Room, DataStore, UI Compose
include(":simulator") // game mô phỏng, chỉ để kiểm thử trên emulator, không giao cho người dùng
