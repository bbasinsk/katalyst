plugins {
    id("katalyst.library")
}

kotlin {
    jvm()
    macosArm64()
    linuxX64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(libs.ktor2.server.core)

                api(project(":http"))
                api(project(":http-openapi"))
                api(project(":schema-json-kotlinx"))
                api(project(":tuple"))

                implementation(project(":validation"))
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.ktor2.server.test.host)
                implementation(libs.ktor2.server.cio)
            }
        }
    }
}
