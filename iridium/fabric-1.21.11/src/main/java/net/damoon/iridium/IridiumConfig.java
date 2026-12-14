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

    /** 지형: 카메라 반대쪽을 향한 면은 그래픽 카드에 보내지 않기 (화면은 똑같음) */
    public boolean faceCulling = true;

    /** 지형: 가까운 조각들(8x4x8)을 한 버퍼에 모아 그리기 명령 한 번으로 그리기 (바꾸면 지형을 다시 만듦) */
    public boolean regionRendering = true;

    /** 지형: 잎 두 겹 너머에 숨은 나뭇잎 안쪽 면 건너뛰기 (바꾸면 지형을 다시 만듦) */
    public boolean leafCulling = true;
    /** 다른 지형에 완전히 가려진 지형 조각을 그리지 않음 (가림 컬링) */
    public boolean terrainOcclusion = true;
    /** 가림 컬링 자동: 몇 초마다 켬/끔 프레임 시간을 짧게 재서, 이 컴퓨터에서 더 빠를 때만 실제로 씀
     *  (빠른 그래픽 카드에서는 가림 계산 시간이 아끼는 시간보다 커서 끄는 편이 빠름) */
    public boolean terrainOcclusionAuto = true;

    /** 벽·땅 뒤에 가려진 몹·아이템·상자 등은 그리지 않기 (따로 도는 스레드가 계산) */
    public boolean occlusionCulling = true;

    /** 몹·상자 모델에서 카메라 반대쪽을 향한 면은 처음부터 만들지 않기 (그래픽 카드가 어차피 버리는 면만, 화면은 똑같음) */
    public boolean entityFaceCulling = true;
    /** 클라이언트 엔티티 틱에서 결과가 뻔한 계산 건너뛰기 (액체 없는 곳의 물 밀림, 움직임 0일 때 엔티티 충돌 찾기, 닫힌 상자 뚜껑 틱) */
    public boolean entityTickFast = true;
    /** 화면에 안 그려진 몹·쉬는 아이템은 틱을 가볍게 (위치 보간·밀기만 하고 나머지는 보일 때 다시) */
    public boolean entityTickCulling = true;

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

    /** 창 입력 확인을, 마지막 확인과 1ms도 안 떨어져 있으면 건너뜀 (FPS 1000 넘을 때만 차이, CPU 절약, 입력은 늦어도 1ms 안에 처리) */
    public boolean lightEventPolling = true;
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

    public boolean faceCullingActive() { return enabled && faceCulling; }
    public boolean regionRenderingActive() { return enabled && regionRendering; }
    public boolean leafCullingActive() { return enabled && leafCulling; }
    public boolean terrainOcclusionActive() { return enabled && terrainOcclusion; }
    public boolean occlusionActive() { return enabled && occlusionCulling; }
    public boolean entityCullingActive() { return enabled && entityCulling; }
    public boolean blockEntityCullingActive() { return enabled && blockEntityCulling; }
    public boolean signTextCullingActive() { return enabled && signTextCulling; }
    public boolean particleLimitActive() { return enabled && particleLimit; }
    public boolean lightEventPollingActive() { return enabled && lightEventPolling; }
    public boolean entityFaceCullingActive() { return enabled && entityFaceCulling; }
    public boolean entityTickFastActive() { return enabled && entityTickFast; }
    public boolean entityTickCullingActive() { return enabled && entityTickCulling; }
    public boolean unfocusedFpsActive() { return enabled && unfocusedFpsLimit && !Iridium.DYNAMIC_FPS_LOADED; }
}
