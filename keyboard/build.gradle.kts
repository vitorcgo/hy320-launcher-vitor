import java.util.Properties

plugins {
    id("com.android.application")
}

// Teclado do controle remoto: app separado e sem nenhuma permissão.
// Um teclado vê tudo o que se digita (inclusive senhas); por isso ele não
// divide processo nem permissões com o launcher, e não acessa a internet.
android {
    namespace = "dev.hy320.keyboard"
    compileSdk = 34

    defaultConfig {
        applicationId = "dev.hy320.keyboard"
        minSdk = 30
        targetSdk = 30
        versionCode = 1
        versionName = "1.0"
    }

    lint {
        disable += "ExpiredTargetSdkVersion"
        // De propósito: um teclado não tem tela nem ícone na lista de apps
        disable += "MissingLeanbackLauncher"
    }

    signingConfigs {
        val propsFile = rootProject.file("keystore.properties")
        if (propsFile.exists()) {
            val props = Properties().apply { propsFile.inputStream().use { load(it) } }
            create("release") {
                storeFile = file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
