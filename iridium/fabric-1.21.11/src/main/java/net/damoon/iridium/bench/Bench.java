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
    /** 네 방향 다음 다섯 번째 구간: 측정 시간 동안 카메라가 한 바퀴 돎 (움직이며 플레이할 때처럼 매 프레임 시야가 바뀜) */
    private static final int DIRS = YAWS.length + 1;

    private static boolean rotating() {
        return dirIndex >= YAWS.length;
    }

    private static float dirYaw() {
        if (!rotating()) return YAWS[dirIndex];
        return warming ? 0f : (float) ((360.0 * sec(stepStart) / MEASURE_SEC) % 360.0);
    }

    private static String dirName() {
        return rotating() ? "회전" : (int) YAWS[dirIndex] + "°";
    }
    /** 주면 측정하는 동안만 JFR 프로파일을 <경로>-terrain.jfr / -entities.jfr 로 저장 */
    private static final String JFR = System.getProperty("iridium.bench.jfr");
    private static jdk.jfr.Recording recording;

    // ---- 프레임 시각 (렌더 스레드에서만 씀) ----
    private static final long[] FRAMES = new long[1 << 21];
    /** 그 프레임이 시작될 때까지 돈 게임 틱 수 (느린 프레임이 틱 때문인지 가려내려고) */
    private static final int[] FRAME_TICKS = new int[1 << 21];
    /** 번갈아 재기에서 그 프레임이 켬 쪽이었는지 */
    private static final boolean[] FRAME_ON = new boolean[1 << 21];
    private static int frameCount, tickTotal;
    /** 장면 시작 때의 "가볍게 돈 엔티티 틱" 누적 수 */
    private static long lightTicks0;

    // ---- 프레임 안 시간 나눠 보기 (렌더 스레드) ----
    public static final int T_LEVEL = 0, T_SWAP = 1, T_OPAQUE = 2, T_TRANSLUCENT = 3, T_OCC = 4, T_TRIPWIRE = 5, T_PREP = 6, T_COLLECT = 7, T_FINISH = 8;
    private static final long[] T_ACC = new long[9], T_START = new long[9], T_MARK = new long[9], T_SCENE = new long[9];

    /** 지형 그룹 그리기 시작/끝 (ChunkSectionLayerGroup 순서: 0 불투명+컷아웃, 1 반투명, 2 실) */
    public static void groupStart(int group) {
        if (group >= 2) {
            timeStart(T_TRIPWIRE);
            return;
        }
        timeStart(T_OPAQUE + group);
        OcclusionProbe.groupStart(group);
    }

    public static void groupEnd(int group) {
        if (group >= 2) {
            timeEnd(T_TRIPWIRE);
            return;
        }
        OcclusionProbe.groupEnd(group);
        timeEnd(T_OPAQUE + group);
    }

    public static void timeStart(int slot) {
        T_START[slot] = System.nanoTime();
    }

    public static void timeEnd(int slot) {
        T_ACC[slot] += System.nanoTime() - T_START[slot];
    }

    /** 이미 잰 시간을 더함 (중첩 호출 등) */
    public static void timeAdd(int slot, long ns) {
        T_ACC[slot] += ns;
    }

    private static long tickT0;
    /** 측정 구간의 게임 틱 시간 합·횟수 ([0]=끔 쪽, [1]=켬 쪽, 번갈아 재기가 아니면 [1]만) */
    private static final long[] tickNs = new long[2], tickN = new long[2];

    public static void tickStart() {
        tickT0 = System.nanoTime();
    }

    public static void tickEnd() {
        if ((step != Step.MEASURE && step != Step.MEASURE2) || warming || tickT0 == 0) return;
        int k = AB != null && abPhase >= 0 && !abCurOn ? 0 : 1;
        tickNs[k] += System.nanoTime() - tickT0;
        tickN[k]++;
    }

    public static boolean active() {
        return LABEL != null && !LABEL.isEmpty();
    }

    /** 매 프레임 시작 (BenchFrameMixin) */
    public static void frame() {
        if (frameCount < FRAMES.length) {
            FRAME_TICKS[frameCount] = tickTotal;
            FRAME_ON[frameCount] = abCurOn;
            FRAMES[frameCount++] = System.nanoTime();
        }
        // 회전 구간: 마우스를 계속 움직이는 실제 플레이처럼 매 프레임 카메라를 돌림 (틱마다 돌리면 프레임 대부분이 멈춘 카메라가 됨)
        if ((step == Step.MEASURE || step == Step.MEASURE2) && rotating() && !warming) look(Minecraft.getInstance(), dirYaw());
    }

    // ---- 진행 상태 ----
    private enum Step { BOOT, JOIN, SETTLE, MEASURE, SPAWN, SPAWN_SETTLE, MEASURE2, DONE }

    private static Step step = Step.BOOT;
    private static long stepStart;
    private static long stableSince;
    private static int lastProgress;
    private static final boolean OCCL = !"false".equals(System.getProperty("iridium.bench.occl"));
    /** -Diridium.bench.ab=<설정 이름>: 방향마다 측정 시간을 8칸으로 나눠 그 설정(true/false)을 번갈아 끄고 켜며 따로 잼.
     *  실행마다 흔들리는 기계 속도의 영향을 없애고 한 기능의 효과만 보려는 것 */
    private static final String AB = System.getProperty("iridium.bench.ab");
    private static final boolean MCPROF = Boolean.getBoolean("iridium.bench.mcprof");
    /** 게임 자체 프로파일러를 켜 둘지 (BenchProfilerMixin) */
    public static boolean profiling;
    private static int abPhase = -1, abFrameMark;
    private static long abTimeMark;
    private static boolean abCurOn;
    private static final long[] abFrames = new long[2];
    private static final double[] abSec = new double[2];

    private static void abSet(boolean on) {
        try {
            java.lang.reflect.Field f = IridiumConfig.class.getField(AB);
            f.setBoolean(IridiumConfig.INSTANCE, on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("iridium.bench.ab: 설정 이름이 틀림: " + AB, e);
        }
    }

    /** 지금 칸을 닫고 잰 프레임을 끔/켬 쪽에 더함 */
    private static void abClose() {
        if (abPhase < 0) return;
        int k = abCurOn ? 1 : 0;
        abFrames[k] += frameCount - abFrameMark;
        abSec[k] += (System.nanoTime() - abTimeMark) / 1e9;
        abPhase = -1;
    }

    private static void abTick() {
        int phase = (int) Math.min(7, sec(stepStart) / (MEASURE_SEC / 8));
        if (phase == abPhase) return;
        abClose();
        abPhase = phase;
        // 방향마다 시작 상태를 바꿔서 순서 효과도 상쇄
        abCurOn = ((phase + dirIndex) & 1) == 1;
        abSet(abCurOn);
        abFrameMark = frameCount;
        abTimeMark = System.nanoTime();
    }
    private static boolean probeAsked;
    private static long probeHidden, probeTotal, probeCutHidden, probeCutTotal;
    private static final long[][] statSum = new long[2][3];
    private static int statDirs;
    private static final StringBuilder probe = new StringBuilder();
    private static int dirIndex;
    private static boolean warming;
    private static int frameMark;
    private static final List<String> OUT = new ArrayList<>();
    private static final List<Double> sceneFrameMs = new ArrayList<>();
    /** 틱이 있던 프레임 / 없던 프레임 (개수, 시간 합) */
    private static final double[] tickFrameMs = new double[2];
    private static final long[] tickFrameN = new long[2];
    /** 번갈아 재기: [끔/켬][틱 없음/있음] */
    private static final double[][] abTickFrameMs = new double[2][2];
    private static final long[][] abTickFrameN = new long[2][2];
    private static final List<Double> tickSlow = new ArrayList<>();
    private static long gcCount0, gcMs0;
    private static double sceneFrames, sceneSec, staticFrames, staticSec;
    private static final StringBuilder scenePer = new StringBuilder();

    public static void init() {
        if (!active()) return;
        Iridium.LOG.info("벤치마크 모드: {}", LABEL);
        ClientTickEvents.END_CLIENT_TICK.register(Bench::tick);
    }

    private static long gcCount() {
        long n = 0;
        for (var g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, g.getCollectionCount());
        return n;
    }

    private static long gcMs() {
        long n = 0;
        for (var g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) n += Math.max(0, g.getCollectionTime());
        return n;
    }

    private static double sec(long since) {
        return (System.nanoTime() - since) / 1e9;
    }

    private static void go(Step s) {
        step = s;
        stepStart = System.nanoTime();
        stableSince = 0;
        lastProgress = 0;
    }

    private static void tick(Minecraft mc) {
        tickTotal++;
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
                // 지형 가림 컬링을 번갈아 잴 때는 자동 판단이 끼어들지 않게
                if (AB != null && AB.startsWith("terrainOcclusion")) IridiumConfig.INSTANCE.terrainOcclusionAuto = false;
                if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) {
                    if (sec(stepStart) > 600) fail(mc, "월드에 들어가지 못함");
                    return;
                }
                if (mc.screen != null) mc.setScreen(null);
                command(mc, "time set 6000", "weather clear", "gamemode creative @a", "gamerule advance_time false",
                        "gamerule advance_weather false", "gamerule spawn_mobs false",
                        "execute positioned " + BX + " 0 " + BZ + " positioned over motion_blocking run tp @a ~ ~10 ~ 0 5");
                // -Diridium.bench.cmds=명령1;명령2 : 자리 잡은 뒤 더 실행할 명령 (예: 바다 찾기). 빈칸은 + 로 씀
                String extra = System.getProperty("iridium.bench.cmds");
                if (extra != null && !extra.isBlank()) command(mc, extra.replace('+', ' ').split(";"));
                go(Step.SETTLE);
            }
            case SETTLE, SPAWN_SETTLE -> {
                if (sec(stepStart) > 2 && !mc.player.getAbilities().flying) {
                    mc.player.getAbilities().flying = true;
                    mc.player.onUpdateAbilities();
                }
                // 네 방향을 번갈아 보면서 기다림 (보이는 조각만 만들어지므로, 잴 방향의 지형이 모두 만들어지게)
                look(mc, YAWS[(int) (sec(stepStart) / 1.5) % YAWS.length]);
                if (mc.screen != null) mc.setScreen(null);
                boolean ready = sec(stepStart) > 8 && chunksReady(mc);
                // 준비가 오래 걸리는 이유를 보려고 20초마다 진행 상황을 남김
                int every = (int) (sec(stepStart) / 20);
                if (every > lastProgress) {
                    lastProgress = every;
                    Iridium.LOG.info("준비 중 {}초: FPS {} | 안 온 청크 {} | {} | {}", every * 20, mc.getFps(), missingChunks(mc), mc.levelRenderer.getSectionStatistics(),
                            mc.levelRenderer.getSectionRenderDispatcher() == null ? "" : mc.levelRenderer.getSectionRenderDispatcher().getStats());
                }
                if (!ready) stableSince = 0;
                else if (stableSince == 0) stableSince = System.nanoTime();
                boolean stable = stableSince != 0 && sec(stableSince) > 4;
                if (stable || sec(stepStart) > 300) {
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
        tickSlow.clear();
        tickFrameMs[0] = tickFrameMs[1] = 0;
        tickFrameN[0] = tickFrameN[1] = 0;
        tickNs[0] = tickNs[1] = tickN[0] = tickN[1] = 0;
        lightTicks0 = net.damoon.iridium.tick.TickCull.skipped;
        for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
            abTickFrameMs[a][b] = 0;
            abTickFrameN[a][b] = 0;
        }
        gcCount0 = gcCount();
        gcMs0 = gcMs();
        sceneFrames = 0;
        staticFrames = 0;
        staticSec = 0;
        abFrames[0] = abFrames[1] = 0;
        abSec[0] = abSec[1] = 0;
        sceneSec = 0;
        scenePer.setLength(0);
        look(mc, YAWS[0]);
    }

    private static final boolean VERIFY = Boolean.getBoolean("iridium.bench.verify");
    /** 확인 모드에서 끄고 켤 설정 (기본: 가림 컬링, enabled 면 Iridium 전체) */
    private static final String VERIFY_FIELD = System.getProperty("iridium.bench.verifyfield", "terrainOcclusion");

    private static boolean verifyGet() {
        try {
            return IridiumConfig.INSTANCE.enabled && IridiumConfig.class.getField(VERIFY_FIELD).getBoolean(IridiumConfig.INSTANCE);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("iridium.bench.verifyfield: " + VERIFY_FIELD, e);
        }
    }

    private static void verifySet(boolean on) {
        try {
            IridiumConfig.class.getField(VERIFY_FIELD).setBoolean(IridiumConfig.INSTANCE, on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("iridium.bench.verifyfield: " + VERIFY_FIELD, e);
        }
    }
    private static int verifyState, verifyMark;
    /** 이번 방향의 측정 결과를 이미 모았는지 (확인 단계에서 틱이 여러 번 지나도 한 번만) */
    private static boolean dirMeasured;

    /** @return true = 아직 확인 중 (이번 틱은 여기서 끝) */
    private static boolean verifyTick(Minecraft mc) {
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        String base = "verify-" + LABEL + "-" + (step == Step.MEASURE ? "terrain" : "entities") + "-" + (int) YAWS[dirIndex];
        switch (verifyState) {
            case 0 -> {
                if (!verifyGet()) return false;
                net.minecraft.client.Screenshot.grab(mc.gameDirectory, base + "-on.png", mc.getMainRenderTarget(), 1, c -> {});
                verifySet(false);
                verifyMark = frameCount;
                verifyState = 1;
                return true;
            }
            case 1 -> {
                if (frameCount < verifyMark + 3) return true;
                net.minecraft.client.Screenshot.grab(mc.gameDirectory, base + "-off.png", mc.getMainRenderTarget(), 1, c -> {});
                verifySet(true);
                verifyMark = frameCount;
                verifyState = 2;
                return true;
            }
            case 2 -> {
                if (frameCount < verifyMark + 3) return true;
                net.minecraft.client.Screenshot.grab(mc.gameDirectory, base + "-on2.png", mc.getMainRenderTarget(), 1, c -> {});
                verifyState = 0;
                return false;
            }
            default -> {
                return false;
            }
        }
    }

    private static void measureTick(Minecraft mc) {
        if (mc.screen != null) mc.setScreen(null);
        look(mc, dirYaw());
        if (warming) {
            if (sec(stepStart) >= WARM_SEC) {
                warming = false;
                frameMark = frameCount;
                if (dirIndex == 0) Arrays.fill(T_SCENE, 0);
                T_ACC[T_OCC] = net.damoon.iridium.terrain.OcclusionCuller.timeNs;
                System.arraycopy(T_ACC, 0, T_MARK, 0, T_ACC.length);
                stepStart = System.nanoTime();
                // -Diridium.bench.mcprof=true: 지형 장면 첫 방향을 재는 동안 게임 자체 프로파일러(F3+L)로 기록 (run/debug/profiling)
                if (MCPROF && step == Step.MEASURE && dirIndex == 0) profiling = true;
            }
            return;
        }
        // 진단: 측정 끝나기 조금 전 한 프레임만 가림 질의로 "그렸지만 완전히 가려진 사각형"을 셈 (-Diridium.bench.occl=true)
        if (OCCL && !rotating() && !probeAsked && !dirMeasured && sec(stepStart) >= MEASURE_SEC - 1.0) {
            probeAsked = true;
            OcclusionProbe.request = true;
            if (Boolean.getBoolean("iridium.bench.tdebug")) {
                net.damoon.iridium.terrain.OccluderBoxes.DEBUG = new java.util.ArrayList<>();
                net.damoon.iridium.terrain.OcclusionCuller.debugDump(mc.gameDirectory.toPath().resolve("occbuf-" + (int) YAWS[dirIndex] + ".pgm"));
            }
        } else if (net.damoon.iridium.terrain.OccluderBoxes.DEBUG != null && !net.damoon.iridium.terrain.OccluderBoxes.DEBUG.isEmpty()) {
            java.util.List<String> d = net.damoon.iridium.terrain.OccluderBoxes.DEBUG;
            net.damoon.iridium.terrain.OccluderBoxes.DEBUG = null;
            d.sort(java.util.Comparator.reverseOrder());
            net.damoon.iridium.terrain.OcclusionCuller.debugDumpFail(mc.gameDirectory.toPath().resolve("occfail-" + (int) YAWS[dirIndex] + ".ppm"));
            line("#   반투명 층 %d개 (%d°):", d.size(), (int) YAWS[dirIndex]);
            for (int i = 0; i < Math.min(40, d.size()); i++) line("#     %s", d.get(i));
        }
        if (AB != null && !dirMeasured && sec(stepStart) < MEASURE_SEC) abTick();
        if (sec(stepStart) < MEASURE_SEC) return;
        if (!dirMeasured) {
            dirMeasured = true;
            if (MCPROF && step == Step.MEASURE && dirIndex == 0) {
                profiling = false;
                net.minecraft.util.profiling.ProfileResults r = ((net.damoon.iridium.mixin.BenchProfilerAccessor) mc).iridium$fpsPieProfiler().getResults();
                r.saveResults(mc.gameDirectory.toPath().resolve("iridium-prof-" + LABEL + ".txt"));
            }
            if (AB != null) {
                abClose();
                abSet(true);
            }
            T_ACC[T_OCC] = net.damoon.iridium.terrain.OcclusionCuller.timeNs;
            for (int i = 0; i < T_ACC.length; i++) T_SCENE[i] += T_ACC[i] - T_MARK[i];
            if (OCCL && probeAsked) {
                probeAsked = false;
                probe.append(String.format(Locale.ROOT, " %d°=%d/%d", (int) YAWS[dirIndex], OcclusionProbe.lastHiddenQuads, OcclusionProbe.lastQuads));
                probeHidden += OcclusionProbe.lastHiddenQuads;
                probeTotal += OcclusionProbe.lastQuads;
                probeCutHidden += OcclusionProbe.lastCutoutHiddenQuads;
                probeCutTotal += OcclusionProbe.lastCutoutQuads;
                for (int g = 0; g < 2; g++) for (int i = 0; i < 3; i++) statSum[g][i] += OcclusionProbe.lastStats[g][i];
                statDirs++;
            }
            long[] t = Arrays.copyOfRange(FRAMES, frameMark, frameCount);
            if (t.length >= 2) {
                double s = (t[t.length - 1] - t[0]) / 1e9;
                sceneFrames += t.length - 1;
                sceneSec += s;
                for (int i = 1; i < t.length; i++) {
                    double ms = (t[i] - t[i - 1]) / 1e6;
                    sceneFrameMs.add(ms);
                    int k = frameMark + i;
                    int ticked = FRAME_TICKS[k] != FRAME_TICKS[k - 1] ? 1 : 0;
                    tickFrameMs[ticked] += ms;
                    tickFrameN[ticked]++;
                    int side = FRAME_ON[k - 1] ? 1 : 0;
                    abTickFrameMs[side][ticked] += ms;
                    abTickFrameN[side][ticked]++;
                    // 틱 있던 프레임은 음수로 표시해서 느린 1% 안의 비율을 셈
                    tickSlow.add(ticked == 1 ? -ms : ms);
                }
                scenePer.append(String.format(Locale.ROOT, " %s=%.1f", dirName(), (t.length - 1) / s));
                if (!rotating()) {
                    staticFrames += t.length - 1;
                    staticSec += s;
                }
            }
        }
        // -Diridium.bench.verify=true (지형 장면): 같은 자리에서 가림 컬링 켬 → 끔 → 켬 으로 연달아 찍어
        // 가림 컬링이 보이는 것을 지우지 않는지 확인 (켬/켬 사이에 바뀐 픽셀은 구름·애니메이션이라 비교에서 뺌)
        if (VERIFY && !rotating() && verifyTick(mc)) return;
        // -Diridium.bench.shots=true: 방향마다 화면을 찍어 둠 (화면이 바닐라와 같은지 확인용, 다음 방향 준비 시간에 묻힘)
        if (Boolean.getBoolean("iridium.bench.shots") && !rotating()) {
            net.minecraft.client.Screenshot.grab(mc.gameDirectory, "bench-" + LABEL + "-" + (step == Step.MEASURE ? "terrain" : "entities") + "-" + (int) YAWS[dirIndex] + ".png",
                    mc.getMainRenderTarget(), 1, c -> {});
        }
        dirIndex++;
        dirMeasured = false;
        if (dirIndex < DIRS) {
            warming = true;
            stepStart = System.nanoTime();
            look(mc, dirYaw());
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
        // 평균 = 고정 네 방향 (예전 결과와 같은 기준), 회전 구간은 따로
        line("%s | %s | 평균 %.1f FPS | 1%% 낮은 %.1f FPS |%s", LABEL, scene, staticSec > 0 ? staticFrames / staticSec : sceneFrames / sceneSec,
                p99 > 0 ? 1000 / p99 : 0, scenePer);
        if (!tickSlow.isEmpty()) {
            tickSlow.sort((a, b) -> Double.compare(Math.abs(b), Math.abs(a)));
            int slow = Math.max(1, tickSlow.size() / 100), slowTicked = 0;
            for (int i = 0; i < slow; i++) if (tickSlow.get(i) < 0) slowTicked++;
            line("#   %s 끊김 나눔: 틱 있는 프레임 %.3f ms (%d개), 틱 없는 프레임 %.3f ms (%d개) | 느린 1%% 프레임 중 틱 있던 것 %d%% | GC %d번 %d ms | 게임 틱 한 번 %.3f ms | 가볍게 돈 엔티티 틱 %.1f개/틱%s", LABEL,
                    tickFrameMs[1] / Math.max(1, tickFrameN[1]), tickFrameN[1], tickFrameMs[0] / Math.max(1, tickFrameN[0]), tickFrameN[0],
                    100 * slowTicked / slow, gcCount() - gcCount0, gcMs() - gcMs0, (tickNs[0] + tickNs[1]) / 1e6 / Math.max(1, tickN[0] + tickN[1]),
                    (double) (net.damoon.iridium.tick.TickCull.skipped - lightTicks0) / Math.max(1, tickN[0] + tickN[1]),
                    AB != null ? String.format(Locale.ROOT, " (끔 %.3f ms / 켬 %.3f ms) | 틱 있는 프레임 끔 %.3f / 켬 %.3f ms, 틱 없는 프레임 끔 %.3f / 켬 %.3f ms",
                            tickNs[0] / 1e6 / Math.max(1, tickN[0]), tickNs[1] / 1e6 / Math.max(1, tickN[1]),
                            abTickFrameMs[0][1] / Math.max(1, abTickFrameN[0][1]), abTickFrameMs[1][1] / Math.max(1, abTickFrameN[1][1]),
                            abTickFrameMs[0][0] / Math.max(1, abTickFrameN[0][0]), abTickFrameMs[1][0] / Math.max(1, abTickFrameN[1][0])) : "");
        }
        if (OCCL && probeTotal > 0) {
            line("#   %s 완전히 가려진 지형 사각형(불투명·컷아웃): %.0f%% (%d/%d) |%s | 그중 컷아웃 %d/%d", LABEL, 100.0 * probeHidden / probeTotal, probeHidden, probeTotal, probe,
                    probeCutHidden, probeCutTotal);
        }
        if (AB != null && abSec[0] > 0 && abSec[1] > 0) {
            double off = abFrames[0] / abSec[0], on = abFrames[1] / abSec[1];
            line("#   %s 번갈아 재기(%s): 끔 %.2f FPS, 켬 %.2f FPS (%+.1f%%)", LABEL, AB, off, on, 100 * (on / off - 1));
        }
        probe.setLength(0);
        probeHidden = probeTotal = probeCutHidden = probeCutTotal = 0;
        // 측정 구간의 프레임당 월드 그리기 / 화면 넘기기 / 나머지
        double frameMs = sceneSec * 1000 / Math.max(1, sceneFrames);
        double levelMs = T_SCENE[T_LEVEL] / 1e6 / Math.max(1, sceneFrames), swapMs = T_SCENE[T_SWAP] / 1e6 / Math.max(1, sceneFrames);
        line("#   %s 프레임당 시간: 월드 그리기 %.3f ms (지형 불투명 %.3f, 반투명 %.3f, 목록 만들기 %.3f [그중 조각 모으기 %.3f, 구역 마무리 %.3f]), 화면 넘기기 %.3f ms, 나머지 %.3f ms", LABEL, levelMs,
                T_SCENE[T_OPAQUE] / 1e6 / Math.max(1, sceneFrames), T_SCENE[T_TRANSLUCENT] / 1e6 / Math.max(1, sceneFrames),
                T_SCENE[T_PREP] / 1e6 / Math.max(1, sceneFrames), T_SCENE[T_COLLECT] / 1e6 / Math.max(1, sceneFrames), T_SCENE[T_FINISH] / 1e6 / Math.max(1, sceneFrames),
                swapMs, frameMs - levelMs - swapMs);
        if (statDirs > 0 && statSum[0][0] > 0) {
            Minecraft mc0 = Minecraft.getInstance();
            double px = (double) mc0.getWindow().getWidth() * mc0.getWindow().getHeight();
            line("#   %s 한 프레임 계산량: 불투명 정점 %dk 삼각형 %dk 픽셀 %dk (화면의 %.1f배) | 반투명 정점 %dk 삼각형 %dk 픽셀 %dk (%.1f배)", LABEL,
                    statSum[0][0] / statDirs / 1000, statSum[0][1] / statDirs / 1000, statSum[0][2] / statDirs / 1000, statSum[0][2] / statDirs / px,
                    statSum[1][0] / statDirs / 1000, statSum[1][1] / statDirs / 1000, statSum[1][2] / statDirs / 1000, statSum[1][2] / statDirs / px);
        }
        for (long[] a : statSum) Arrays.fill(a, 0);
        statDirs = 0;
        if (!Boolean.getBoolean("iridium.off") && !net.damoon.iridium.IridiumMixinPlugin.TERRAIN_REPLACED) {
            line("#   %s 가림 컬링: 조각 %d개 중 %d개 가려서 뺌(전체 중 화면 밖 %d), 면 묶음 %d개 더 뺌, 엔티티 %d개·블록 엔티티 %d개 뺌, 계산 시간 %.2f ms/프레임", LABEL, net.damoon.iridium.terrain.OcclusionCuller.lastTested,
                    net.damoon.iridium.terrain.OcclusionCuller.lastCulled, net.damoon.iridium.terrain.OcclusionCuller.lastOffscreen, net.damoon.iridium.terrain.OcclusionCuller.lastCulledGroups,
                    net.damoon.iridium.terrain.DepthCulling.lastEntitiesHidden, net.damoon.iridium.terrain.DepthCulling.lastBlockEntitiesHidden,
                    T_SCENE[T_OCC] / 1e6 / Math.max(1, sceneFrames));
            long fp = net.damoon.iridium.terrain.OcclusionCuller.fullPasses, rf = net.damoon.iridium.terrain.OcclusionCuller.reusedFrames;
            long lb = net.damoon.iridium.terrain.ChunkListBuilder.builtFrames, lr = net.damoon.iridium.terrain.ChunkListBuilder.reusedFrames;
            line("#   %s 가림 자동 판단: 켬 %d번 / 전체 %d번 (마지막 시험 켬 %.2f ms, 끔 %.2f ms) | 지난 가림 계산 다시 씀 %d%% | 지난 그릴 목록 다시 씀 %d%% | 새 가림 계산 한 번 %.2f ms, 비용이 커서 건너뜀 %d번", LABEL,
                    net.damoon.iridium.terrain.OcclusionGovernor.decisionsOn, net.damoon.iridium.terrain.OcclusionGovernor.decisions,
                    net.damoon.iridium.terrain.OcclusionGovernor.lastOnNs / 1e6, net.damoon.iridium.terrain.OcclusionGovernor.lastOffNs / 1e6,
                    fp + rf == 0 ? 0 : (int) (100 * rf / (fp + rf)), lb + lr == 0 ? 0 : (int) (100 * lr / (lb + lr)),
                    net.damoon.iridium.terrain.OcclusionCuller.fullPassNs / 1e6, net.damoon.iridium.terrain.OcclusionCuller.skippedPasses);
            long[] w = net.damoon.iridium.terrain.ChunkListBuilder.REBUILD_WHY;
            line("#   %s 그릴 목록 다시 만든 이유: 보이는 목록 %d, 조각 바뀜 %d, 개수 %d, 카메라 %d, 가림 새 계산 %d, 기타 %d", LABEL, w[0], w[1], w[2], w[3], w[4], w[5]);
            long tn = Math.max(1, net.damoon.iridium.terrain.OcclusionCuller.timeNs);
            line("#   %s 가림 계산 나눔: 검사 %d%%, 가리개 그리기 %d%%, 꽉 찬 이웃 %d%%", LABEL, 100 * net.damoon.iridium.terrain.OcclusionCuller.testNs / tn,
                    100 * net.damoon.iridium.terrain.OcclusionCuller.drawNs / tn, 100 * net.damoon.iridium.terrain.OcclusionCuller.neighborNs / tn);
            line("#   %s 지형: 구역 그리기 %d번 (조각 %d개), 사각형 %d개 그림 / %d개 건너뜀, 구역 버퍼 %d개 %.1f MB, 가려서 숨긴 것 %d",
                    LABEL, net.damoon.iridium.terrain.RegionRenderer.lastRegionDraws, net.damoon.iridium.terrain.RegionRenderer.lastSectionsBatched,
                    net.damoon.iridium.terrain.FaceCulling.lastDrawnQuads, net.damoon.iridium.terrain.FaceCulling.lastSkippedQuads,
                    net.damoon.iridium.terrain.RegionRenderer.arenaCount(), net.damoon.iridium.terrain.RegionRenderer.bytesLive() / 1048576.0,
                    net.damoon.iridium.Stats.occluded);
            int[] d = net.damoon.iridium.terrain.RegionRenderer.lastVanillaDraws, q = net.damoon.iridium.terrain.RegionRenderer.lastVanillaQuads;
            int[] hd = net.damoon.iridium.terrain.RegionRenderer.lastHiddenDraws, hq = net.damoon.iridium.terrain.RegionRenderer.lastHiddenQuads;
            line("#   %s 조각별로 그린 것: 불투명 %d번/%d, 컷아웃 %d번/%d, 반투명 %d번/%d, 실 %d번/%d (그리기 수/사각형 수) | 가려서 뺀 반투명 %d번/%d, 실 %d번/%d",
                    LABEL, d[0], q[0], d[1], q[1], d[2], q[2], d[3], q[3], hd[2], hq[2], hd[3], hq[3]);
            line("#   %s 반투명: 조각 %d개를 그리기 %d번으로 묶음 (먼 것부터)", LABEL,
                    net.damoon.iridium.terrain.RegionRenderer.lastTranslucentSections, net.damoon.iridium.terrain.RegionRenderer.lastTranslucentGroups);
        }
        line("#   %s 빈 엔티티 윤곽선 합성 건너뜀: 지금까지 %d번 | 몹 모델 뒷면 건너뜀: 지금까지 면 %d개 / 쓴 면 %d개", LABEL, net.damoon.iridium.render.OutlineTracker.skipped,
                net.damoon.iridium.render.ModelFaceCull.culledQuads, net.damoon.iridium.render.ModelFaceCull.keptQuads);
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

    private static int missingChunks(Minecraft mc) {
        int cx = mc.player.chunkPosition().x, cz = mc.player.chunkPosition().z;
        int r = mc.options.getEffectiveRenderDistance() - 1, n = 0;
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                if (dx * dx + dz * dz > r * r) continue;
                if (mc.level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false) == null) n++;
            }
        }
        return n;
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
