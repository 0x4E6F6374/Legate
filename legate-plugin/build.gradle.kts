val velocityApiVersion: String by project
val nettyVersion: String by project
val shadowVersion: String by project

plugins {
    id("com.gradleup.shadow") version "8.3.5"
}

dependencies {
    implementation(project(":legate-common"))
    implementation(project(":legate-adapter-v3"))
    implementation(project(":legate-adapter-ctd"))
    implementation(project(":legate-adapter-v4"))

    compileOnly("com.velocitypowered:velocity-api:$velocityApiVersion")
    annotationProcessor("com.velocitypowered:velocity-api:$velocityApiVersion")
    compileOnly("io.netty:netty-transport:$nettyVersion")
    compileOnly("io.netty:netty-handler:$nettyVersion")
}

tasks {
    shadowJar {
        archiveBaseName.set("legate")
        archiveClassifier.set("")
        mergeServiceFiles()

        // Velocity provides Netty and SLF4J at runtime
        dependencies {
            exclude(dependency("io.netty:.*"))
            exclude(dependency("org.slf4j:.*"))
        }
    }

    build {
        dependsOn(shadowJar)
    }
}
