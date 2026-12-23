plugins {
    id("katalyst.library")
    id("katalyst.android-library")
}

kotlin {
    jvm()
    androidLibrary {
        namespace = "io.github.bbasinsk.http"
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
                api(project(":schema"))
                api(project(":validation"))
                api(libs.kotlinx.coroutines.core)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(project(":tuple"))
            }
        }
    }
}
