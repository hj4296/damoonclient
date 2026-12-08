plugins {
    idea
    java
    id("gg.essential.loom") version "0.10.0.+"
    id("dev.architectury.architectury-pack200") version "0.1.3"
}

group = "net.damoon"
version = "1.0.1"

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(8))
}

loom {
    forge {
        pack200Provider.set(dev.architectury.pack200.java.Pack200Adapter())
    }
    // 개발 실행: 1.8.9 Forge는 launchwrapper로 시작해야 함
    runConfigs.getByName("client").setDefaultMainClass("net.minecraft.launchwrapper.Launch")
}

// 1.8.9 Forge는 리소스와 클래스가 같은 폴더에 있어야 개발 실행 시 리소스를 찾음
// ../common: 모든 버전이 같이 쓰는 코드·리소스 (망토 목록, 공유 서버 통신)
sourceSets.main {
    java.srcDir("../common/java")
    resources.srcDir("../common/resources")
    output.setResourcesDir(sourceSets.main.flatMap { it.java.classesDirectory })
}

repositories {
    mavenCentral()
}

dependencies {
    minecraft("com.mojang:minecraft:1.8.9")
    mappings("de.oceanlabs.mcp:mcp_stable:22-1.8.9")
    forge("net.minecraftforge:forge:1.8.9-11.15.1.2318-1.8.9")
}

tasks.withType(JavaCompile::class) {
    options.encoding = "UTF-8"
}

tasks.processResources {
    inputs.property("version", project.version)
    filesMatching("mcmod.info") {
        expand("version" to project.version)
    }
}

base.archivesName.set("allcapes-forge-1.8.9")

// 개발 실행(runClient)도 Java 8로 (1.8.9는 Java 8 전용)
tasks.withType(JavaExec::class) {
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}
