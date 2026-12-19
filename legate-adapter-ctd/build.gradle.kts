val velocityApiVersion: String by project
val nettyVersion: String by project

dependencies {
    api(project(":legate-common"))
    api(project(":legate-adapter-v3"))
    compileOnly("com.velocitypowered:velocity-api:$velocityApiVersion")
    compileOnly("io.netty:netty-transport:$nettyVersion")
}
