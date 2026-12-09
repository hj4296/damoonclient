plugins {
    idea
    java
    id("gg.essential.loom") version "0.10.0.+"
    id("dev.architectury.architectury-pack200") version "0.1.3"
    id("com.github.johnrengelman.shadow") version "7.1.2"
}

group = "net.damoon"
version = "1.3.0"

// 만들 마인크래프트 버전: gradle build -Pmc=1.12.2 (기본 1.8.9)
// 버전마다 [MCP 이름표, Forge] — Forge 는 빌드 도구가 읽을 수 있는 판 (만든 jar 는 같은 MC 의 다른 Forge 판에서도 돎)
val targets = mapOf(
    "1.8.9" to listOf("22-1.8.9", "1.8.9-11.15.1.2318-1.8.9"),
    "1.9.4" to listOf("26-1.9.4", "1.9.4-12.17.0.2317-1.9.4"),
    "1.10.2" to listOf("29-1.10.2", "1.10.2-12.18.3.2511"),
    "1.11.2" to listOf("32-1.11", "1.11.2-13.20.1.2588"),
    "1.12.2" to listOf("39-1.12", "1.12.2-14.23.5.2847"),
)
val mc = (findProperty("mc") as String?) ?: "1.8.9"
val target = targets[mc] ?: throw GradleException("지원하지 않는 버전: $mc (가능: ${targets.keys})")
extra["mcVersion"] = mc
// 버전마다 빌드 폴더를 따로 (build/1.12.2/...)
layout.buildDirectory.set(layout.projectDirectory.dir("build/$mc"))
apply(from = "preprocess.gradle")

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(8))
}

loom {
    launchConfigs {
        "client" {
            // 개발 실행에서도 믹스인을 켬
            arg("--tweakClass", "org.spongepowered.asm.launch.MixinTweaker")
            property("mixin.debug.verbose", "true")
            // 성능 측정용 창 크기: gradle runClient -PmcSize=427x240
            (project.findProperty("mcSize") as String?)?.split("x")?.let {
                arg("--width")
                arg(it[0])
                arg("--height")
                arg(it[1])
            }
        }
    }
    forge {
        pack200Provider.set(dev.architectury.pack200.java.Pack200Adapter())
        mixinConfig("damoon.mixins.json")
    }
    mixin {
        defaultRefmapName.set("damoon.refmap.json")
    }
    // 개발 실행: 1.8.9 Forge는 launchwrapper로 시작해야 함
    runConfigs.getByName("client").setDefaultMainClass("net.minecraft.launchwrapper.Launch")
}

// 소스: preprocess 가 이 버전에 맞게 고친 것 (src/main/java + ../common/java)
// 옛 Forge 는 리소스와 클래스가 같은 폴더에 있어야 개발 실행 시 리소스를 찾음
sourceSets.main {
    java.setSrcDirs(listOf(layout.buildDirectory.dir("pre/java")))
    resources.setSrcDirs(listOf(layout.buildDirectory.dir("pre/resources")))
    output.setResourcesDir(sourceSets.main.flatMap { it.java.classesDirectory })
}
tasks.named("compileJava") { dependsOn("preprocess") }
tasks.named("processResources") { dependsOn("preprocess") }

repositories {
    mavenCentral()
    maven("https://repo.spongepowered.org/repository/maven-public/")
}

// 완성된 jar 에 같이 넣을 라이브러리 (믹스인)
val shadowImpl: Configuration by configurations.creating {
    configurations.implementation.get().extendsFrom(this)
}

dependencies {
    minecraft("com.mojang:minecraft:$mc")
    mappings("de.oceanlabs.mcp:mcp_stable:${target[0]}")
    forge("net.minecraftforge:forge:${target[1]}")

    shadowImpl("org.spongepowered:mixin:0.7.11-SNAPSHOT") {
        isTransitive = false
    }
    annotationProcessor("org.spongepowered:mixin:0.8.5-SNAPSHOT")
}

tasks.withType(JavaCompile::class) {
    options.encoding = "UTF-8"
}

base.archivesName.set("damoon-core-forge-$mc")

tasks.withType(Jar::class) {
    manifest.attributes(
        mapOf(
            "FMLCorePluginContainsFMLMod" to "true",
            "ForceLoadAsMod" to "true",
            "TweakClass" to "org.spongepowered.asm.launch.MixinTweaker",
            "MixinConfigs" to "damoon.mixins.json"
        )
    )
}

tasks.shadowJar {
    archiveClassifier.set("dev-with-deps")
    configurations = listOf(shadowImpl)
}

tasks.named<net.fabricmc.loom.task.RemapJarTask>("remapJar") {
    archiveClassifier.set("")
    input.set(tasks.shadowJar.get().archiveFile)
    dependsOn(tasks.shadowJar)
}

tasks.jar {
    archiveClassifier.set("dev")
}

tasks.assemble.get().dependsOn(tasks.named("remapJar"))

// 릴리스용 이름으로 복사: build/release/damoon-core-forge-<버전>.jar
tasks.register<Copy>("release") {
    from(tasks.named<net.fabricmc.loom.task.RemapJarTask>("remapJar").flatMap { it.archiveFile })
    into(layout.projectDirectory.dir("build/release"))
    rename { "damoon-core-forge-$mc.jar" }
}

// 개발 실행(runClient)도 Java 8로 (옛 Forge 는 Java 8 전용)
tasks.withType(JavaExec::class) {
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}
