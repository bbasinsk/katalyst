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
                implementation(libs.hocon)
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }
    }
}
