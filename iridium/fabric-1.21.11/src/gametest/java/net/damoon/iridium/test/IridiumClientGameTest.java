package net.damoon.iridium.test;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.Stats;
import net.damoon.iridium.screen.IridiumScreen;
import net.damoon.iridium.tick.TickCull;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * 실제 게임을 켜서 Iridium 기능을 확인하는 자동 테스트.
 * 평지 월드에 멀리 소 300마리, 상자 64개, 표지판 32개를 깔고 Iridium을 끈 상태/켠 상태를 비교합니다.
 */
public class IridiumClientGameTest implements FabricClientGameTest {
    private static final Logger LOG = LoggerFactory.getLogger("Iridium 테스트");
    private final List<String> report = new ArrayList<>();

    @Override
    public void runTest(ClientGameTestContext ctx) {
        // 벤치마크 월드 만들기(-Diridium.benchgen=...)나 Iridium을 끈 실행에서는 기능 테스트를 건너뜀
        if (System.getProperty("iridium.benchgen") != null || Boolean.getBoolean("iridium.off")) return;
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        cfg.unfocusedFpsLimit = false; // 가상 화면은 창 포커스가 없어서 측정이 왜곡되지 않게

        // 한국어, 엔티티 거리 150%, FPS 제한 없음 (렌더 거리는 월드에 들어간 뒤 10으로 올림)
        ctx.runOnClient(mc -> {
            mc.options.entityDistanceScaling().set(1.5);
            // 메뉴·로딩 화면의 배경 흐림은 그래픽 카드 없는 기계(llvmpipe)에서 프레임마다 아주 비쌈. 테스트 도구는 월드를 여는 동안
            // 게임 화면과 서버를 한 걸음씩 맞춰 돌려서, 화면이 느리면 서버가 계속 밀려 청크 준비가 멈춤 (GitHub에서 "Timeout loading world")
            mc.options.menuBackgroundBlurriness().set(0);
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            mc.options.languageCode = "ko_kr";
            mc.getLanguageManager().setSelected("ko_kr");
            mc.reloadResourcePacks();
        });
        ctx.waitFor(mc -> mc.getOverlay() == null, 1200);

        // 1) 메뉴: 설정 화면의 Iridium 버튼 → Iridium 설정 화면
        ctx.setScreen(() -> new OptionsScreen(new TitleScreen(), Minecraft.getInstance().options));
        ctx.waitTicks(5);
        ctx.takeScreenshot("iridium-01-options");
        ctx.clickScreenButton("iridium.button");
        ctx.waitForScreen(IridiumScreen.class);
        ctx.waitTicks(3);
        ctx.takeScreenshot("iridium-02-settings-menu");
        ctx.setScreen(() -> null);

        // GitHub 기계에서 가끔 테스트 서버가 스폰 영역 준비 중 멈춤: 45초 안에 월드가 안 열리면 모든 스레드가 어디서 멈췄는지 기록
        Thread dumper = new Thread(() -> {
            try {
                Thread.sleep(45_000);
            } catch (InterruptedException e) {
                return;
            }
            StringBuilder sb = new StringBuilder("월드가 45초 안에 안 열림: 스레드 상태\n");
            for (var e : Thread.getAllStackTraces().entrySet()) {
                Thread t = e.getKey();
                sb.append("\"").append(t.getName()).append("\" ").append(t.getState()).append('\n');
                for (StackTraceElement el : e.getValue()) sb.append("    at ").append(el).append('\n');
            }
            LOG.warn(sb.toString());
        }, "Iridium 테스트 감시");
        dumper.setDaemon(true);
        dumper.start();
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            dumper.interrupt();
            sp.getClientWorld().waitForChunksRender();
            TestServerContext server = sp.getServer();
            server.runCommand("time set noon");
            server.runCommand("weather clear");
            server.runCommand("forceload add 0 -48 112 48");
            server.runCommand("tp @a 0 -60 0 -90 0");
            // 렌더 거리 10 (다문 런처 기본값)
            ctx.runOnClient(mc -> mc.options.renderDistance().set(10));
            ctx.waitTicks(20);

            // 멀리(66~80칸) 소 300마리 — Iridium 기본 64칸 밖. 바닐라는 이 설정에서 소를 약 128칸까지 그림
            // (테스트 서버는 80칸 안의 엔티티만 클라이언트에 보내므로 80칸 안에 배치)
            for (int i = 0; i < 300; i++) {
                server.runCommand("summon cow " + (66 + (i % 5) * 2) + " -60 " + (-30 + i / 5) + " {NoAI:1b,Silent:1b}");
            }
            // 가까이(20~38칸) 소 20마리 — Iridium을 켜도 보여야 함
            for (int i = 0; i < 20; i++) {
                server.runCommand("summon cow " + (20 + (i % 10) * 2) + " -60 " + (-4 + (i / 10) * 8) + " {NoAI:1b,Silent:1b}");
            }
            // 51~60칸 거리의 상자 64개 (바닐라 64칸 안, Iridium 기본 48칸 밖) → 통째로 숨김
            server.runCommand("fill 45 -60 -40 45 -57 -25 chest[facing=west]");
            // 33~40칸 거리의 표지판 16개 (Iridium 기본 24칸 밖) → 나무판만 보이고 글자는 숨김
            server.runCommand("fill 32 -60 8 32 -60 23 oak_sign[rotation=4]{front_text:{messages:[\"Iridium\",\"far\",\"\",\"\"]}}");
            // 10칸 거리의 표지판 4개 → 글자가 보여야 함
            server.runCommand("fill 10 -60 3 10 -60 6 oak_sign[rotation=4]{front_text:{messages:[\"Iridium\",\"near\",\"\",\"\"]}}");
            // 소 320마리가 클라이언트에 도착하고 청크가 그려질 때까지 대기 (최대 1분)
            for (int i = 0; i < 60 && ctx.computeOnClient(mc -> mc.level.getEntityCount()) < 321; i++) ctx.waitTicks(20);
            ctx.waitTicks(100);
            int known = ctx.computeOnClient(mc -> mc.level.getEntityCount());
            log("클라이언트가 아는 엔티티: %d", known);
            check(known >= 300, "소환한 소가 클라이언트에 다 보여야 함 (테스트 준비)");

            // 2) 끈 상태 vs 켠 상태
            Result off = measure(ctx, false, "iridium-03-off");
            Result on = measure(ctx, true, "iridium-04-on");
            log("그린 엔티티: 끔 %d → 켬 %d (숨긴 엔티티 %d)", off.entities, on.entities, on.hiddenEntities);
            log("그린 블록 엔티티: 끔 %d → 켬 %d (숨긴 블록 엔티티 %d)", off.blockEntities, on.blockEntities, on.hiddenBlockEntities);
            log("숨긴 표지판 글자: 끔 %d → 켬 %d", off.hiddenSigns, on.hiddenSigns);
            log("FPS (소프트웨어 렌더링): 끔 %.1f → 켬 %.1f (%+.0f%%)", off.fps, on.fps, (on.fps / off.fps - 1) * 100);

            check(off.hiddenEntities == 0 && off.hiddenBlockEntities == 0 && off.hiddenSigns == 0, "끈 상태에서는 아무것도 숨기지 않아야 함");
            check(on.hiddenEntities >= 250, "켠 상태에서 먼 소 대부분을 숨겨야 함");
            check(on.hiddenBlockEntities >= 50, "먼 상자를 숨겨야 함");
            check(on.hiddenSigns >= 12, "먼 표지판 글자를 숨겨야 함");
            // 실제로 그린 개수 (다른 모드가 월드 렌더링을 바꾸면 셀 수 없을 수 있어서, 셀 수 있을 때만 확인)
            if (off.entities > 0) {
                check(off.entities >= 300, "끈 상태에서는 바닐라처럼 먼 소도 그려야 함");
                check(on.entities >= 20, "가까운 소 20마리는 계속 보여야 함");
                check(off.entities - on.entities >= 250, "그리는 엔티티 수가 크게 줄어야 함");
            } else {
                log("(그린 엔티티 수는 다른 렌더링 모드 때문에 셀 수 없어 건너뜀)");
            }
            if (off.blockEntities > 0) {
                check(off.blockEntities - on.blockEntities >= 50, "그리는 블록 엔티티 수가 줄어야 함");
            } else {
                log("(그린 블록 엔티티 수는 다른 렌더링 모드 때문에 셀 수 없어 건너뜀)");
            }

            // 3) 파티클 제한: 불꽃 파티클 2만 개를 한 번에 뿌려 봄
            int particlesOff = burstParticles(ctx, server, false);
            int particlesOn = burstParticles(ctx, server, true);
            log("파티클 2만 개 뿌린 뒤 실제 개수: 끔 %d → 켬 %d (최대 %d)", particlesOff, particlesOn, cfg.maxParticles);
            check(particlesOff > cfg.maxParticles, "끈 상태에서는 바닐라처럼 많이 생겨야 함");
            check(particlesOn <= cfg.maxParticles, "켠 상태에서는 최대 개수를 넘지 않아야 함");
            ctx.waitTicks(10);
            ctx.takeScreenshot("iridium-05-particles");

            // 4) 엔티티 틱 최적화(액체 없는 곳 건너뛰기)가 물 판정을 바꾸지 않는지: 클라이언트 쪽 엔티티의 "물에 있음"
            cfg.enabled = true;
            // (카메라 앞쪽에 둠: EntityCulling 같은 모드는 안 보이는 엔티티의 틱을 건너뛰어서 물 판정이 안 바뀜)
            server.runCommand("fill 12 -60 -10 14 -59 -8 water");
            server.runCommand("summon cow 13.5 -60 -8.5 {NoAI:1b,Silent:1b,CustomName:\"iridium-wet\"}");
            server.runCommand("summon cow 13.5 -60 9.5 {NoAI:1b,Silent:1b,CustomName:\"iridium-dry\"}");
            ctx.waitTicks(20);
            check(ctx.computeOnClient(mc -> inWater(mc, "iridium-wet")) == Boolean.TRUE, "물속 소는 클라이언트에서도 물에 있어야 함");
            check(ctx.computeOnClient(mc -> inWater(mc, "iridium-dry")) == Boolean.FALSE, "마른 땅의 소는 물에 없어야 함");
            // 이미 "액체 없음"으로 센 구역에 물을 붓고 빼기 (블록이 바뀔 때 개수를 고치는지)
            server.runCommand("setblock 13 -60 9 water");
            ctx.waitTicks(10);
            check(ctx.computeOnClient(mc -> inWater(mc, "iridium-dry")) == Boolean.TRUE, "물을 부으면 바로 물에 있어야 함");
            // 그새 옆으로 흘러 퍼진 물까지 모두 비움
            server.runCommand("fill 9 -60 5 17 -59 13 air replace water");
            ctx.waitTicks(10);
            check(ctx.computeOnClient(mc -> inWater(mc, "iridium-dry")) == Boolean.FALSE, "물을 빼면 다시 물에 없어야 함");

            // 5) 안 보이는 몹 틱 줄이기: 카메라 뒤(서쪽) 소는 틱을 가볍게 돌지만, 서버가 옮긴 자리로는 따라오고 보이면 바로 원래대로
            boolean ecLoaded = net.damoon.iridium.cull.Occlusion.YIELD;
            server.runCommand("summon cow -12.5 -60 0.5 {NoAI:1b,Silent:1b,CustomName:\"iridium-behind\"}");
            ctx.waitTicks(60);
            long light0 = ctx.computeOnClient(mc -> TickCull.skipped);
            ctx.waitTicks(20);
            long light1 = ctx.computeOnClient(mc -> TickCull.skipped);
            log("가볍게 돈 엔티티 틱: 20틱 동안 %d번", light1 - light0);
            if (ecLoaded) check(light1 == light0, "EntityCulling이 있으면 틱 줄이기는 그쪽에 맡겨야 함");
            else check(light1 - light0 >= 10, "카메라 뒤 소는 틱을 가볍게 돌아야 함");
            check(ctx.computeOnClient(mc -> recentlyDrawn(mc, "iridium-dry")) == Boolean.TRUE, "앞에 보이는 소는 그린 것으로 표시돼야 함");
            server.runCommand("tp @e[name=iridium-behind] -14.5 -60 3.5");
            ctx.waitTicks(20);
            check(ctx.computeOnClient(mc -> near(mc, "iridium-behind", -14.5, -60, 3.5)) == Boolean.TRUE, "카메라 뒤 소도 서버가 옮긴 자리로 따라와야 함");
            server.runCommand("setblock -15 -60 3 water");
            ctx.waitTicks(10);
            // 뒤돌아보면 보이게 되어 원래 틱으로 돌아가고 물 판정도 맞아야 함
            ctx.runOnClient(mc -> turn(mc, 90f));
            ctx.waitTicks(10);
            check(ctx.computeOnClient(mc -> recentlyDrawn(mc, "iridium-behind")) == Boolean.TRUE, "돌아보면 뒤에 있던 소를 그려야 함");
            check(ctx.computeOnClient(mc -> inWater(mc, "iridium-behind")) == Boolean.TRUE, "돌아본 뒤에는 물에 있는 것으로 바로 맞아야 함");
            server.runCommand("fill -20 -60 -3 -10 -59 9 air replace water");
            ctx.runOnClient(mc -> turn(mc, -90f));
            ctx.waitTicks(10);

            // 6) 월드 안에서 설정 화면 (실시간 통계 줄)
            ctx.waitTicks(40);
            ctx.setScreen(() -> new IridiumScreen(null));
            ctx.waitTicks(10);
            ctx.takeScreenshot("iridium-06-settings-ingame");
            ctx.setScreen(() -> null);
        } finally {
            IridiumConfig.INSTANCE = new IridiumConfig();
            try {
                Files.write(FabricLoader.getInstance().getGameDir().resolve("iridium-test-results.txt"), report, StandardCharsets.UTF_8);
            } catch (Exception e) {
                LOG.warn("결과 파일 저장 실패", e);
            }
        }
        LOG.info("Iridium 테스트 모두 통과");
    }

    private record Result(int entities, int blockEntities, int hiddenEntities, int hiddenBlockEntities, int hiddenSigns, double fps) {}

    private Result measure(ClientGameTestContext ctx, boolean enabled, String screenshot) {
        IridiumConfig.INSTANCE.enabled = enabled;
        ctx.waitTicks(20);
        long frames0 = ctx.computeOnClient(mc -> Stats.frames);
        long t0 = System.nanoTime();
        ctx.waitTicks(100);
        long frames1 = ctx.computeOnClient(mc -> Stats.frames);
        double fps = (frames1 - frames0) / ((System.nanoTime() - t0) / 1e9);
        Result r = ctx.computeOnClient(mc -> new Result(TestCounters.entities, TestCounters.blockEntities,
                Stats.lastEntities, Stats.lastBlockEntities, Stats.lastSignTexts, fps));
        log("[%s] 그린 엔티티 %d, 블록 엔티티 %d / 숨김 엔티티 %d, 블록 엔티티 %d, 표지판 글자 %d / %.1f FPS",
                enabled ? "켬" : "끔", r.entities, r.blockEntities, r.hiddenEntities, r.hiddenBlockEntities, r.hiddenSigns, fps);
        ctx.takeScreenshot(screenshot);
        return r;
    }

    private int burstParticles(ClientGameTestContext ctx, TestServerContext server, boolean enabled) {
        IridiumConfig.INSTANCE.enabled = enabled;
        ctx.runOnClient(mc -> mc.particleEngine.clearParticles());
        ctx.waitTicks(2);
        server.runCommand("particle minecraft:flame 15 -58 0 3 2 3 0 20000 force");
        ctx.waitTicks(3);
        return ctx.computeOnClient(mc -> Integer.parseInt(mc.particleEngine.countParticles()));
    }

    /** 플레이어가 고개를 돌리듯 클라이언트에서 시점만 돌림 (서버 순간이동 없이) */
    private static void turn(Minecraft mc, float yaw) {
        mc.player.setYRot(yaw);
        mc.player.setYHeadRot(yaw);
        mc.player.yRotO = yaw;
        mc.player.setXRot(0f);
        mc.player.xRotO = 0f;
    }

    /** 이름으로 찾은 클라이언트 엔티티가 최근 3프레임 안에 그려졌는지 (못 찾으면 null) */
    private static Boolean recentlyDrawn(Minecraft mc, String name) {
        net.minecraft.world.entity.Entity e = find(mc, name);
        return e == null ? null : TickCull.frame - ((net.damoon.iridium.cull.Drawn) e).iridium$drawnFrame() <= 2;
    }

    /** 이름으로 찾은 클라이언트 엔티티가 그 자리(0.05칸 안)에 있는지 */
    private static Boolean near(Minecraft mc, String name, double x, double y, double z) {
        net.minecraft.world.entity.Entity e = find(mc, name);
        return e == null ? null : e.position().distanceToSqr(x, y, z) < 0.05 * 0.05;
    }

    private static net.minecraft.world.entity.Entity find(Minecraft mc, String name) {
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
            if (e.hasCustomName() && name.equals(e.getCustomName().getString())) return e;
        }
        return null;
    }

    /** 이름으로 찾은 클라이언트 엔티티가 물에 있는지 (못 찾으면 null) */
    private static Boolean inWater(Minecraft mc, String name) {
        for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering()) {
            if (e.hasCustomName() && name.equals(e.getCustomName().getString())) return e.isInWater();
        }
        return null;
    }

    private void log(String fmt, Object... args) {
        String line = String.format(fmt, args);
        report.add(line);
        LOG.info(line);
    }

    private void check(boolean ok, String what) {
        log("%s %s", ok ? "[통과]" : "[실패]", what);
        if (!ok) throw new AssertionError("Iridium 테스트 실패: " + what);
    }
}
