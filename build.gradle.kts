plugins { java }

group = "com.craftwar"
version = "1.2.1"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.10-R0.1-SNAPSHOT")
    compileOnly("net.luckperms:api:5.4")
}

java { toolchain.languageVersion.set(JavaLanguageVersion.of(21)) }

sourceSets {
    main {
        java {
            setSrcDirs(listOf("."))
            include("**/*.java")
            exclude("tests/**", "build/**")
        }
        resources {
            setSrcDirs(listOf("."))
            include("plugin.yml", "config.yml")
        }
    }
}

tasks.withType<JavaCompile> { options.encoding = "UTF-8" }

tasks.jar { archiveFileName.set("CraftWarTAB-1.2.1.jar") }
