val velocityApiVersion: String by project
val nettyVersion: String by project

dependencies {
    api(project(":legate-common"))
    compileOnly("com.velocitypowered:velocity-api:$velocityApiVersion")
    compileOnly("io.netty:netty-transport:$nettyVersion")
    compileOnly("io.netty:netty-codec:$nettyVersion")
}
