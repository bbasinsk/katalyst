plugins {
    id("katalyst.library")
    id("org.jetbrains.kotlin.plugin.serialization")
}

kotlin {
    jvm()
    macosArm64()
    linuxX64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":schema-json"))
                implementation(project(":schema-json-kotlinx"))
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation("com.networknt:json-schema-validator:1.5.9")
            }
        }
    }
}
