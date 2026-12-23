import org.gradle.kotlin.dsl.libs

plugins {
    id("katalyst.library")
}

kotlin {
    jvm()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":schema"))
                implementation(project(":validation"))
                implementation(libs.avro)
                // Avro 1.12.2 asks for Jackson 2.22.1, which has high-severity advisories fixed in 2.22.3.
                // Direct dependencies, because Maven ignores a BOM that a dependency imports.
                runtimeOnly(libs.jackson.core)
                runtimeOnly(libs.jackson.databind)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)

                implementation(project(":schema-json-kotlinx")) // for verifying avro schemas
            }
        }
    }
}
