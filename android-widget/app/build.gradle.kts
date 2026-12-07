plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub Actions에서 빌드할 때마다 번호가 올라가서, 새 APK를 덮어 설치할 수 있다
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "io.github.youngjae47.familyschedule"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.youngjae47.familyschedule"
        minSdk = 26 // 안드로이드 8.0 이상
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // 가족끼리 직접 설치하는 앱이라 서명 키를 리포지토리에 함께 둔다.
    // 늘 같은 키로 서명해야 새 버전을 지우지 않고 덮어 설치할 수 있다. (README 참고)
    signingConfigs {
        create("family") {
            storeFile = file("family-widget.keystore")
            storePassword = "familywidget"
            keyAlias = "family"
            keyPassword = "familywidget"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("family")
        }
        debug {
            signingConfig = signingConfigs.getByName("family")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // 안드로이드 기본 기능만 쓴다 (추가 라이브러리 없음)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // PC에서 시험할 때 org.json 실제 구현
}
