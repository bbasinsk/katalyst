import org.gradle.api.attributes.plugin.GradlePluginApiVersion
import org.gradle.plugin.devel.tasks.PluginUnderTestMetadata
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    id("katalyst.gradle-plugin")
}

val kotlinPluginUnderTestClasspath by configurations.creating {
    isCanBeConsumed = false
    // Kotlin publishes a separate plugin variant per Gradle version, so ask for the one this build runs.
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_RUNTIME))
        attribute(
            GradlePluginApiVersion.GRADLE_PLUGIN_API_VERSION_ATTRIBUTE,
            objects.named(GradleVersion.current().version)
        )
    }
}

dependencies {
    implementation(project(":http"))
    implementation(project(":http-openapi"))
    implementation(libs.kotlinx.serialization.json)
    implementation(gradleApi())
    compileOnly(libs.kotlin.multiplatform)
    testImplementation(gradleTestKit())
    testImplementation(kotlin("test-junit5"))
    testRuntimeOnly("org.junit.jupiter:junit-jupiter-engine:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.11.4")
    add(kotlinPluginUnderTestClasspath.name, libs.kotlin.multiplatform)
}

gradlePlugin {
    plugins {
        create("openapi") {
            id = "io.github.bbasinsk.http-openapi"
            implementationClass = "io.github.bbasinsk.http.gradle.OpenApiPlugin"
            displayName = "Katalyst OpenAPI Generator"
            description = "Generate OpenAPI specs from Katalyst HTTP endpoints at build time"
        }
    }
}

tasks.named<PluginUnderTestMetadata>("pluginUnderTestMetadata") {
    pluginClasspath.from(kotlinPluginUnderTestClasspath)
}

tasks.test {
    useJUnitPlatform()
    systemProperty("kotlinVersion", libs.versions.kotlin.get())
}

tasks.withType<GenerateModuleMetadata> {
    enabled = false
}

mavenPublishing {
    publishToMavenCentral()

    signAllPublications()

    coordinates(group.toString(), "http-openapi-gradle-plugin", version.toString())

    pom {
        name = "Katalyst OpenAPI Gradle Plugin"
        description = "Generate OpenAPI specs from Katalyst HTTP endpoints at build time"
        url = "https://github.com/bbasinsk/katalyst"
        inceptionYear = "2024"

        developers {
            developer {
                id = "bbasinsk"
                name = "Ben Basinski"
            }
        }

        licenses {
            license {
                name = "The Apache License, Version 2.0"
                url = "https://www.apache.org/licenses/LICENSE-2.0.txt"
            }
        }

        scm {
            url = "https://github.com/bbasinsk/katalyst"
            connection = "scm:git:git://github.com/bbasinsk/katalyst.git"
            developerConnection = "scm:git:ssh://github.com/bbasinsk/katalyst.git"
        }
    }
}
