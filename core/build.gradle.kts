plugins {
    kotlin("jvm")
}

kotlin { jvmToolchain(21) }

dependencies {
    // Core is deliberately framework-free: no Spring, no JPA, no Jackson.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.junit.jupiter:junit-jupiter:5.14.0")
}

tasks.test { useJUnit() }
