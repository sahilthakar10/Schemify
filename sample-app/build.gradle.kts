plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.codeint.schemify.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.codeint.schemify.sample"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Tell the processor where to write schemas
ksp {
    arg("intermediateDir", layout.buildDirectory.dir("generated/schemify/${project.name}").get().asFile.absolutePath)
}

dependencies {
    implementation(project(":schemify-annotations"))
    ksp(project(":schemify-processor"))
}
