plugins {
    id("katalyst.library")
    id("katalyst.android-library")
}

kotlin {
    jvm()
    androidLibrary {
        namespace = "io.github.bbasinsk.http.client.ktor3"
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
                api(libs.ktor3.client.core)
                api(project(":http"))
                api(project(":schema-json"))
            }
        }
        val jsTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.ktor3.client.mock)
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.ktor3.client.cio)
                implementation(libs.ktor3.server.test.host)
                implementation(libs.ktor3.server.cio)
                implementation(libs.ktor3.server.content.negotiation)
                implementation(libs.ktor3.serialization.kotlinx.json)
                implementation(libs.ktor3.client.mock)
                implementation(project(":http-server-ktor-3"))
                implementation(project(":http-avro"))
            }
        }
    }
}
