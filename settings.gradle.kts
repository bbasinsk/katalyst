pluginManagement {
    includeBuild("convention-plugins")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "Katalyst"

include(":schema")
include(":schema-avro")
include(":schema-hocon")
include(":schema-json")
include(":schema-json-kotlinx")
include(":schema-json-schema")
include(":schema-kotlinx-datetime")

include(":http")
include(":http-avro")
include(":http-server-ktor-2")
include(":http-server-ktor-3")
include(":http-client-ktor-3")
include(":http-openapi")
include(":http-openapi-gradle-plugin")

include(":tuple")
include(":validation")
