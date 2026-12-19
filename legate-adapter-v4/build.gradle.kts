val velocityApiVersion: String by project

dependencies {
    api(project(":legate-common"))
    compileOnly("com.velocitypowered:velocity-api:$velocityApiVersion")
}
