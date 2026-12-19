val velocityApiVersion: String by project
val nettyVersion: String by project
val junitVersion: String by project

dependencies {
    compileOnly("com.velocitypowered:velocity-api:$velocityApiVersion")
    api("io.netty:netty-buffer:$nettyVersion")

    testImplementation("com.velocitypowered:velocity-api:$velocityApiVersion")
    testImplementation(platform("org.junit:junit-bom:$junitVersion"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
