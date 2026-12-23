plugins {
    id("katalyst.library")
}

kotlin {
    jvm()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":http"))
                implementation(project(":schema-avro"))
            }
        }
    }
}
