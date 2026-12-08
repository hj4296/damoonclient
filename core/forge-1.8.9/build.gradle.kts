plugins {
    idea
    java
    id("gg.essential.loom") version "0.10.0.+"
    id("dev.architectury.architectury-pack200") version "0.1.3"
    id("com.github.johnrengelman.shadow") version "7.1.2"
}

group = "net.damoon"
version = "1.2.0"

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

// 1.8.9 Forge는 리소스와 클래스가 같은 폴더에 있어야 개발 실행 시 리소스를 찾음
// ../common: 세 버전이 같이 쓰는 다문 코드 (설정, 모드 목록, 메뉴, HUD)
sourceSets.main {
    java.srcDir("../common/java")
    output.setResourcesDir(sourceSets.main.flatMap { it.java.classesDirectory })
}

repositories {
    mavenCentral()
    maven("https://repo.spongepowered.org/repository/maven-public/")
}

// 완성된 jar 에 같이 넣을 라이브러리 (믹스인)
val shadowImpl: Configuration by configurations.creating {
    configurations.implementation.get().extendsFrom(this)
}

dependencies {
    minecraft("com.mojang:minecraft:1.8.9")
    mappings("de.oceanlabs.mcp:mcp_stable:22-1.8.9")
    forge("net.minecraftforge:forge:1.8.9-11.15.1.2318-1.8.9")

    shadowImpl("org.spongepowered:mixin:0.7.11-SNAPSHOT") {
        isTransitive = false
    }
    annotationProcessor("org.spongepowered:mixin:0.8.5-SNAPSHOT")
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

base.archivesName.set("damoon-core-forge-1.8.9")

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

// 개발 실행(runClient)도 Java 8로 (1.8.9는 Java 8 전용)
tasks.withType(JavaExec::class) {
    javaLauncher.set(javaToolchains.launcherFor(java.toolchain))
}
