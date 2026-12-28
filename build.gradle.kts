// The Spring Boot version also fixes the versions of the libraries below,
// including Flyway and the PostgreSQL driver.
plugins {
    java
    jacoco
    id("org.springframework.boot") version "4.2.1"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.rj_4.spendcairn"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

// Spring Boot's version list does not name Spring Modulith, which checks the borders between modules.
val modulithVersion = "2.2.0"
// Nor MapStruct, which writes the code that copies one class into another.
val mapstructVersion = "1.6.3"

// gradle.lockfile lists the exact version of every library. The build fails if it would use
// another one, and Trivy reads the file to find libraries with known flaws.
dependencyLocking {
    lockAllConfigurations()
    // Also fails when the lock file, or a configuration's entry in it, is missing.
    lockMode = LockMode.STRICT
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    // Includes the JDBC starter, whose JdbcTemplate UserTransaction and the tests use.
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    // Refuses every request without a session, except the few that auth/security/SecurityConfig names.
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // Checks Google's signed ID tokens.
    implementation("org.springframework.security:spring-security-oauth2-jose")

    // Only the @NamedInterface mark of a package that other modules may use. The server does not need it.
    compileOnly("org.springframework.modulith:spring-modulith-api:$modulithVersion")

    // Lombok writes the getters of the entities, and MapStruct the mappers, both while compiling.
    // The binding makes MapStruct wait for Lombok's getters.
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    implementation("org.mapstruct:mapstruct:$mapstructVersion")
    annotationProcessor("org.mapstruct:mapstruct-processor:$mapstructVersion")
    annotationProcessor("org.projectlombok:lombok-mapstruct-binding:0.2.0")

    // Flyway needs a separate module for PostgreSQL.
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    // ModuleBoundariesTest: fails when a module uses what another one keeps to itself.
    testImplementation("org.springframework.modulith:spring-modulith-core:$modulithVersion")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// A mapper's target field that nothing fills fails the build.
tasks.compileJava {
    options.compilerArgs.add("-Amapstruct.unmappedTargetPolicy=ERROR")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()

    // Gradle cannot see the database. Without this line it could report the tests
    // as up to date and not run them, also when the database is missing.
    doNotTrackState("The tests depend on a PostgreSQL database that Gradle cannot see")

    testLogging {
        events("passed", "skipped", "failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

/**
 * Lists the compiled classes that count towards line coverage. Left out of the figure and its check:
 * - SpendCairnApplication only starts Spring Boot and sends errors that nothing catches to the log.
 *   SafeLogsTest checks the latter through main().
 *
 * Throws no exceptions.
 *
 * @return the class files of the application, without the ones left out.
 */
fun coveredClasses(): FileCollection = sourceSets.main.get().output.classesDirs.asFileTree
    .matching { exclude("**/SpendCairnApplication.class") }

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    classDirectories.setFrom(coveredClasses())
    reports {
        xml.required = true
        csv.required = true
    }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    classDirectories.setFrom(coveredClasses())
    violationRules {
        rule {
            limit {
                // The minimum for every repository (decision 0002 in spend-cairn).
                counter = "LINE"
                minimum = "0.80".toBigDecimal()
            }
        }
    }
}

tasks.check {
    dependsOn(tasks.jacocoTestReport, tasks.jacocoTestCoverageVerification)
}
