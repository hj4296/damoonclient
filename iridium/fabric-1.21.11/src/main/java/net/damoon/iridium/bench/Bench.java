package net.damoon.iridium.bench;

import com.mojang.blaze3d.systems.RenderSystem;
import net.damoon.iridium.Iridium;
import net.damoon.iridium.IridiumConfig;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 성능 비교용 벤치마크 (-Diridium.bench=<이름> 을 줄 때만 동작, 평소에는 아무것도 안 함).
 * 실제 게임 그대로(게임 루프·내장 서버가 따로 도는 상태)에서 FPS를 잽니다. -Diridium.off=true 로 Iridium을 꺼도 돌아서
 * 바닐라·Sodium 등 어떤 조합에서도 똑같은 장면을 잴 수 있어요.
 *
 * 장면 1 "지형": 미리 만든 보통 월드, 렌더 거리 12, 나무 꼭대기 위 10칸에서 네 방향
 * 장면 2 "엔티티": 같은 곳에 몹 360 · 아이템 120 · 상자 100 · 표지판 40 (모두 48칸 안)
 * 결과는 게임 폴더의 iridium-bench.txt 에 덧붙이고 게임을 끕니다.
 * 월드는 --quickPlaySingleplayer 로 바로 들어갑니다.
 */
public final class Bench {
    public static final String LABEL = System.getProperty("iridium.bench");
    private static final int BX = Integer.getInteger("iridium.bench.x", 0);
    private static final int BZ = Integer.getInteger("iridium.bench.z", 0);
    private static final int RD = Integer.getInteger("iridium.bench.rd", 12);
    private static final double WARM_SEC = Double.parseDouble(System.getProperty("iridium.bench.warm", "3"));
    private static final double MEASURE_SEC = Double.parseDouble(System.getProperty("iridium.bench.sec", "10"));
    private static final boolean ENTITIES = !Boolean.getBoolean("iridium.bench.noentities");
    private static final float[] YAWS = {0f, 90f, 180f, 270f};
    /** 주면 측정하는 동안만 JFR 프로파일을 <경로>-terrain.jfr / -entities.jfr 로 저장 */
    private static final String JFR = System.getProperty("iridium.bench.jfr");
    private static jdk.jfr.Recording recording;

    // ---- 프레임 시각 (렌더 스레드에서만 씀) ----
    private static final long[] FRAMES = new long[1 << 21];
    private static int frameCount;

    public static boolean active() {
        return LABEL != null && !LABEL.isEmpty();
    }

    /** 매 프레임 시작 (BenchFrameMixin) */
    public static void frame() {
        if (frameCount < FRAMES.length) FRAMES[frameCount++] = System.nanoTime();
    }

    // ---- 진행 상태 ----
    private enum Step { BOOT, JOIN, SETTLE, MEASURE, SPAWN, SPAWN_SETTLE, MEASURE2, DONE }

    private static Step step = Step.BOOT;
    private static long stepStart;
    private static long stableSince;
    private static int dirIndex;
    private static boolean warming;
    private static int frameMark;
    private static final List<String> OUT = new ArrayList<>();
    private static final List<Double> sceneFrameMs = new ArrayList<>();
    private static double sceneFrames, sceneSec;
    private static final StringBuilder scenePer = new StringBuilder();

    public static void init() {
        if (!active()) return;
        Iridium.LOG.info("벤치마크 모드: {}", LABEL);
        ClientTickEvents.END_CLIENT_TICK.register(Bench::tick);
    }

    private static double sec(long since) {
        return (System.nanoTime() - since) / 1e9;
    }

    private static void go(Step s) {
        step = s;
        stepStart = System.nanoTime();
        stableSince = 0;
    }

    private static void tick(Minecraft mc) {
        switch (step) {
            case BOOT -> {
                mc.options.renderDistance().set(RD);
                mc.options.simulationDistance().set(8);
                mc.options.framerateLimit().set(260); // 260 = 제한 없음
                mc.options.enableVsync().set(false);
                // 바닐라는 1분 동안 입력이 없으면 FPS를 30으로 묶음 → 측정 동안은 끔
                mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
                IridiumConfig.INSTANCE.unfocusedFpsLimit = false;
                mc.options.cloudStatus().set(CloudStatus.FANCY);
                mc.options.entityDistanceScaling().set(1.0);
                mc.options.pauseOnLostFocus = false;
                mc.options.chunkSectionFadeInTime().set(0.0);
                String renderer = RenderSystem.getDevice().getRenderer() + " / " + RenderSystem.getDevice().getVersion();
                String mods = FabricLoader.getInstance().getAllMods().stream()
                        .map(m -> m.getMetadata().getId())
                        .filter(id -> !id.startsWith("fabric") && !id.equals("java") && !id.equals("minecraft") && !id.equals("mixinextras"))
                        .sorted().collect(Collectors.joining(","));
                line("# %s | %s | mods=%s | iridium.off=%s | %s", LABEL, renderer, mods, System.getProperty("iridium.off", "false"),
                        "1".equals(System.getenv("GALLIUM_NOOP")) ? "GALLIUM_NOOP" : "llvmpipe");
                go(Step.JOIN);
            }
            case JOIN -> {
                if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
                    if (sec(stepStart) > 600) fail(mc, "월드에 들어가지 못함");
                    return;
                }
                if (mc.screen != null) mc.setScreen(null);
                command(mc, "time set 6000", "weather clear", "gamemode creative @a", "gamerule advance_time false",
                        "gamerule advance_weather false", "gamerule spawn_mobs false",
                        "execute positioned " + BX + " 0 " + BZ + " positioned over motion_blocking run tp @a ~ ~10 ~ 0 5");
                go(Step.SETTLE);
            }
            case SETTLE, SPAWN_SETTLE -> {
                if (sec(stepStart) > 2 && !mc.player.getAbilities().flying) {
                    mc.player.getAbilities().flying = true;
                    mc.player.onUpdateAbilities();
                }
                look(mc, 0f);
                if (mc.screen != null) mc.setScreen(null);
                boolean ready = sec(stepStart) > 5 && chunksReady(mc);
                if (!ready) stableSince = 0;
                else if (stableSince == 0) stableSince = System.nanoTime();
                boolean stable = stableSince != 0 && sec(stableSince) > 5;
                if (stable || sec(stepStart) > 480) {
                    if (!stable) line("# 경고: 청크를 다 기다리지 못하고 진행 (%.0f초)", sec(stepStart));
                    else Iridium.LOG.info("청크 준비 {}초", (int) sec(stepStart));
                    startScene(mc, step == Step.SETTLE ? Step.MEASURE : Step.MEASURE2);
                }
            }
            case MEASURE, MEASURE2 -> measureTick(mc);
            case SPAWN -> {
                spawnEntities(mc);
                go(Step.SPAWN_SETTLE);
            }
            case DONE -> {}
        }
    }

    private static void startScene(Minecraft mc, Step s) {
        go(s);
        if (JFR != null) {
            try {
                recording = new jdk.jfr.Recording(jdk.jfr.Configuration.getConfiguration("profile"));
                recording.start();
            } catch (Exception e) {
                Iridium.LOG.warn("JFR 시작 실패", e);
            }
        }
        dirIndex = 0;
        warming = true;
        sceneFrameMs.clear();
        sceneFrames = 0;
        sceneSec = 0;
        scenePer.setLength(0);
        look(mc, YAWS[0]);
    }

    private static void measureTick(Minecraft mc) {
        if (mc.screen != null) mc.setScreen(null);
        look(mc, YAWS[dirIndex]);
        if (warming) {
            if (sec(stepStart) >= WARM_SEC) {
                warming = false;
                frameMark = frameCount;
                stepStart = System.nanoTime();
            }
            return;
        }
        if (sec(stepStart) < MEASURE_SEC) return;
        long[] t = Arrays.copyOfRange(FRAMES, frameMark, frameCount);
        if (t.length >= 2) {
            double s = (t[t.length - 1] - t[0]) / 1e9;
            sceneFrames += t.length - 1;
            sceneSec += s;
            for (int i = 1; i < t.length; i++) sceneFrameMs.add((t[i] - t[i - 1]) / 1e6);
            scenePer.append(String.format(Locale.ROOT, " %d°=%.1f", (int) YAWS[dirIndex], (t.length - 1) / s));
        }
        dirIndex++;
        if (dirIndex < YAWS.length) {
            warming = true;
            stepStart = System.nanoTime();
            look(mc, YAWS[dirIndex]);
            return;
        }
        String scene = step == Step.MEASURE ? "지형" : "엔티티";
        if (recording != null) {
            try {
                recording.stop();
                recording.dump(java.nio.file.Path.of(JFR + (step == Step.MEASURE ? "-terrain.jfr" : "-entities.jfr")));
                recording.close();
            } catch (Exception e) {
                Iridium.LOG.warn("JFR 저장 실패", e);
            }
            recording = null;
        }
        sceneFrameMs.sort(null);
        double p99 = sceneFrameMs.isEmpty() ? 0 : sceneFrameMs.get(Math.min(sceneFrameMs.size() - 1, (int) (sceneFrameMs.size() * 0.99)));
        line("%s | %s | 평균 %.1f FPS | 1%% 낮은 %.1f FPS |%s", LABEL, scene, sceneFrames / sceneSec, p99 > 0 ? 1000 / p99 : 0, scenePer);
        if (step == Step.MEASURE && ENTITIES) {
            go(Step.SPAWN);
        } else {
            finish(mc);
        }
    }

    private static void look(Minecraft mc, float yaw) {
        if (mc.player == null) return;
        mc.player.setYRot(yaw);
        mc.player.setXRot(5f);
        mc.player.yRotO = yaw;
        mc.player.xRotO = 5f;
        mc.player.setDeltaMovement(0, 0, 0);
    }

    /** 플레이어 주변 청크가 다 들어오고, 그릴 지형 조각이 모두 만들어졌는지 */
    private static boolean chunksReady(Minecraft mc) {
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        int r = mc.options.getEffectiveRenderDistance() - 1;
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dz * dz > r * r) continue;
                if (mc.level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false) == null) return false;
            }
        }
        return mc.levelRenderer.hasRenderedAllSections();
    }

    private static void spawnEntities(Minecraft mc) {
        int px = (int) Math.floor(mc.player.getX()), pz = (int) Math.floor(mc.player.getZ());
        List<String> cmds = new ArrayList<>();
        String[] mobs = {"cow", "sheep", "pig", "zombie", "skeleton", "villager", "chicken", "creeper", "spider"};
        int n = 0;
        for (int gx = -9; gx < 9; gx++) {
            for (int gz = -10; gz < 10; gz++) {
                int x = px + gx * 5 + 2, z = pz + gz * 5 + 2;
                cmds.add("execute positioned " + x + " 0 " + z + " positioned over motion_blocking_no_leaves run summon " + mobs[n++ % mobs.length]
                        + " ~ ~ ~ {NoAI:1b,Silent:1b,PersistenceRequired:1b}");
            }
        }
        String[] items = {"diamond_sword", "apple", "oak_log", "iron_ingot", "bread", "torch", "bow", "emerald", "stone", "gold_ingot", "cake", "shield"};
        for (int i = 0; i < 120; i++) {
            int x = px + (i % 12) * 7 - 40, z = pz + (i / 12) * 8 - 38;
            cmds.add("execute positioned " + x + " 0 " + z + " positioned over motion_blocking_no_leaves run summon item ~ ~0.5 ~ {Item:{id:\""
                    + items[i % items.length] + "\",count:1},Age:-32768,PickupDelay:32767,NoGravity:1b}");
        }
        for (int i = 0; i < 100; i++) {
            int x = px + (i % 10) * 8 - 37, z = pz + (i / 10) * 8 - 35;
            cmds.add("execute positioned " + x + " 0 " + z + " positioned over motion_blocking_no_leaves run setblock ~ ~ ~ chest[facing=north]");
        }
        for (int i = 0; i < 40; i++) {
            int x = px + (i % 8) * 10 - 35, z = pz + (i / 8) * 15 - 33;
            cmds.add("execute positioned " + x + " 0 " + z + " positioned over motion_blocking_no_leaves run setblock ~ ~ ~ oak_sign[rotation=8]{front_text:{messages:[\"Damoon\",\"Iridium\",\"bench\",\"" + i + "\"]}}");
        }
        command(mc, cmds.toArray(new String[0]));
    }

    private static void command(Minecraft mc, String... cmds) {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            for (String c : cmds) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c);
        });
    }

    private static void finish(Minecraft mc) {
        int entities = mc.level == null ? 0 : mc.level.getEntityCount();
        line("# 끝 (클라이언트 엔티티 %d)", entities);
        write();
        go(Step.DONE);
        mc.stop();
    }

    private static void fail(Minecraft mc, String why) {
        line("# 실패: %s", why);
        write();
        go(Step.DONE);
        mc.stop();
    }

    private static void write() {
        try {
            Files.write(FabricLoader.getInstance().getGameDir().resolve("iridium-bench.txt"), OUT, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            Iridium.LOG.warn("벤치마크 결과 저장 실패", e);
        }
        OUT.clear();
    }

    private static void line(String fmt, Object... args) {
        String s = String.format(Locale.ROOT, fmt, args);
        OUT.add(s);
        Iridium.LOG.info(s);
    }
}
