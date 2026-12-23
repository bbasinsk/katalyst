plugins {
    id("katalyst.library")
}

kotlin {
    jvm()
//    macosArm64()
//    linuxX64()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(libs.ktor3.server.core)
                implementation(libs.ktor3.server.compression)

                api(project(":http"))
                api(project(":http-openapi"))
                api(project(":schema-json"))
                api(project(":tuple"))

                implementation(project(":validation"))
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.ktor3.server.test.host)
                implementation("ch.qos.logback:logback-classic:1.5.12")
                implementation(libs.ktor3.server.cio)
                implementation(libs.ktor3.server.netty)
                implementation(libs.ktor3.server.call.logging)
                implementation(libs.ktor3.client.content.negotiation)
                implementation(libs.ktor3.server.content.negotiation)
                implementation(libs.ktor3.serialization.kotlinx.json)
                implementation(project(":http-avro"))
                implementation(libs.avro) // for checking bodies against Apache's own reader and writer
            }
        }
    }
}
