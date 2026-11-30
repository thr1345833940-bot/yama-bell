plugins { kotlin("jvm") }
kotlin { jvmToolchain(17) }

val smoke by tasks.registering(JavaExec::class) {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass.set("org.yamabell.core.SmokeKt")
}
tasks.check { dependsOn(smoke) }
