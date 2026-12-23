plugins {
    id("katalyst.library")
    id("katalyst.android-library")
}

kotlin {
    jvm()
    androidLibrary {
        namespace = "io.github.bbasinsk.schema.json.kotlinx"
        compileSdk = 36
        minSdk = 21
    }
    macosArm64()
    iosArm64()
    iosSimulatorArm64()
    linuxX64()
    js {
        browser()
        nodejs()
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":validation"))
                api(project(":schema-json"))
                api(libs.kotlinx.io)
                api(libs.kotlinx.serialization.json)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
