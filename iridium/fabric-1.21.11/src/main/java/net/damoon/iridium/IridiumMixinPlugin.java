package net.damoon.iridium;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import net.fabricmc.loader.api.FabricLoader;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * -Diridium.off=true 로 켜면 Iridium의 믹스인을 하나도 적용하지 않음 (바닐라와 똑같이 동작).
 * 벤치마크에서 같은 실행 환경으로 "Iridium 없음"을 재기 위한 스위치. (벤치마크의 프레임 기록만 예외)
 */
public final class IridiumMixinPlugin implements IMixinConfigPlugin {
    public static final boolean OFF = Boolean.getBoolean("iridium.off");
    /** Sodium 같은 지형 렌더러 교체 모드 */
    public static final boolean TERRAIN_REPLACED = Stream.of("sodium", "embeddium", "rubidium", "nvidium", "bobby_sodium")
            .anyMatch(FabricLoader.getInstance()::isModLoaded);
    private static final boolean BENCH = System.getProperty("iridium.bench") != null;
    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");
    /** 엔티티 물리(충돌·액체)를 이미 최적화하는 모드: 있으면 Iridium의 엔티티 틱 최적화는 그 모드에 맡김 */
    public static final boolean TICK_REPLACED = Stream.of("lithium", "vmp", "canary", "radium")
            .anyMatch(FabricLoader.getInstance()::isModLoaded);

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        // 벤치마크용 프레임 기록은 -Diridium.bench 일 때만, Iridium을 꺼도 적용
        if (mixinClassName.endsWith(".BenchFrameMixin") || mixinClassName.endsWith(".BenchTickMixin") || mixinClassName.endsWith(".BenchSwapMixin") || mixinClassName.endsWith(".BenchGroupMixin") || mixinClassName.endsWith(".BenchProfilerMixin") || mixinClassName.endsWith(".BenchProfilerAccessor")) return BENCH;
        if (OFF) return false;
        if (mixinClassName.contains(".tick.")) return !TICK_REPLACED;
        // Fabric API 안쪽 클래스: 없으면(이름이 바뀐 버전) 건너뜀
        if (mixinClassName.endsWith(".IndigoMeshCapacityMixin")) return classExists(targetClassName);
        // 몹 모델 뒷면 건너뛰기를 부르는 자리: Sodium은 큐브 쪽 첫머리에 붙으므로 그때만 같은 자리, 아니면 할당 없는 부르는 쪽 자리
        if (mixinClassName.endsWith(".ModelCubeInjectMixin")) return SODIUM;
        if (mixinClassName.endsWith(".ModelPartCubeMixin")) return !SODIUM;
        // 지형 렌더링을 통째로 바꾸는 모드(Sodium 등)가 있으면 지형 쪽은 그 모드에 맡김
        if (mixinClassName.contains(".terrain.")) {
            if (TERRAIN_REPLACED) return false;
            // Fabric API 안쪽 클래스: 없으면(이름이 바뀐 버전) 건너뜀
            if (mixinClassName.endsWith(".IndigoBlockRenderInfoMixin")) return classExists(targetClassName);
            return true;
        }
        return true;
    }

    private static boolean classExists(String name) {
        return IridiumMixinPlugin.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }

    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
