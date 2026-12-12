package net.damoon.iridium;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** config/iridium.json 에 저장되는 설정. 값은 렌더 스레드에서만 읽고 바꿉니다. */
public final class IridiumConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 전체 켜기/끄기 (끄면 모든 기능이 바닐라처럼 동작) */
    public boolean enabled = true;

    /** 먼 엔티티 숨기기 */
    public boolean entityCulling = true;
    public int entityDistance = 64;
    /** 플레이어는 거리와 상관없이 항상 표시 (PvP용) */
    public boolean alwaysRenderPlayers = true;

    /** 먼 블록 엔티티(상자·표지판·현수막·머리 등) 숨기기 */
    public boolean blockEntityCulling = true;
    public int blockEntityDistance = 48;

    /** 먼 표지판 글자 숨기기 (표지판 자체는 보임) */
    public boolean signTextCulling = true;
    public int signTextDistance = 24;

    /** 파티클 최대 개수 */
    public boolean particleLimit = true;
    public int maxParticles = 4000;

    /** 다른 창을 보고 있을 때 FPS 제한 */
    public boolean unfocusedFpsLimit = true;
    public int unfocusedFps = 30;

    public static IridiumConfig INSTANCE = new IridiumConfig();

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("iridium.json");
    }

    public static void load() {
        Path f = file();
        if (Files.exists(f)) {
            try {
                IridiumConfig c = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), IridiumConfig.class);
                if (c != null) INSTANCE = c.clamp();
            } catch (Exception e) {
                Iridium.LOG.warn("iridium.json을 읽지 못해 기본값을 씁니다: {}", e.toString());
            }
        }
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(file().getParent());
            Files.writeString(file(), GSON.toJson(INSTANCE), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Iridium.LOG.warn("iridium.json을 저장하지 못했습니다: {}", e.toString());
        }
    }

    /** 손으로 고친 설정 파일에 이상한 값이 있어도 안전한 범위로 맞춤 */
    private IridiumConfig clamp() {
        entityDistance = clamp(entityDistance, 16, 128);
        blockEntityDistance = clamp(blockEntityDistance, 16, 128);
        signTextDistance = clamp(signTextDistance, 4, 64);
        maxParticles = clamp(maxParticles, 500, 16000);
        unfocusedFps = clamp(unfocusedFps, 5, 60);
        return this;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // ---- 믹스인에서 쓰는 빠른 확인용 ----

    public boolean entityCullingActive() { return enabled && entityCulling; }
    public boolean blockEntityCullingActive() { return enabled && blockEntityCulling; }
    public boolean signTextCullingActive() { return enabled && signTextCulling; }
    public boolean particleLimitActive() { return enabled && particleLimit; }
    public boolean unfocusedFpsActive() { return enabled && unfocusedFpsLimit && !Iridium.DYNAMIC_FPS_LOADED; }
}
