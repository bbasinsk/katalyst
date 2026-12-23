plugins {
    id("katalyst.library")
    id("katalyst.android-library")
}

kotlin {
    jvm()
    androidLibrary {
        namespace = "io.github.bbasinsk.schema.kotlinx.datetime"
        compileSdk = 36
        minSdk = 21
    }
    macosArm64()
    iosArm64()
    iosSimulatorArm64()
    linuxX64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":schema"))
                // TODO: make sure this blends with other versions of kotlinx-serialization
                api(libs.kotlinx.datetime)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
