package net.damoon.core;
//#if MC >= 1.20.2 && MC < 26.1

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
//#if MC >= 1.21.2
import net.minecraft.world.entity.EntitySpawnReason;
//#endif
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 성능 측정 (-Ddamoon.bench=true 일 때만): 월드에 들어가면 몹·아이템·상자·파티클이 많은
 * 무거운 장면을 만들고, 다문 최적화를 껐을 때와 켰을 때의 FPS 를 번갈아 재서 기록함.
 */
final class Bench {
    private static final boolean ENABLED = Boolean.getBoolean("damoon.bench");
    private static final int WARM = 80, MEASURE = 200, ROUNDS = 3;
    /** 첫 구간 앞에 더 기다릴 틱 (청크·셰이더 로딩이 끝나도록) */
    private static final int FIRST_WARM = 300;

    private static int ticks, stage = -1, stageTicks;
    private static final List<Integer> samples = new ArrayList<>();
    private static final double[] sum = new double[2];
    private static final int[] count = new int[2];
    private static final StringBuilder report = new StringBuilder();
    private static final Random RANDOM = new Random(42);

    private Bench() {}

    static void init() {
        if (ENABLED) Damoon.log("성능 측정 모드: 월드에 들어가면 자동으로 시작합니다", null);
    }

    static void tick(Minecraft mc) {
        if (!ENABLED || mc.level == null || mc.player == null) return;
        // 가상 화면에서는 창이 늘 초점을 잃은 상태라, 일시정지 메뉴가 뜨지 않게 함
        mc.options.pauseOnLostFocus = false;
        if (mc.screen != null && !DEMO.contains("menu")) mc.setScreen(null);
        ticks++;
        if (stage >= 0 && stage < ROUNDS * 2 && DEMO.isEmpty()) particles(mc);
        if (stage == -1) {
            if (ticks == 40) freezeWorld(mc);
            if (ticks < 200) return;
            if (DEMO.isEmpty()) scene(mc);
            else look(mc);
            stage = 0;
            stageTicks = HOLD == null ? -FIRST_WARM : 0;
            set(mc, HOLD != null && HOLD.equals("on"));
            return;
        }
        if (HOLD != null) {
            if (SPIN != 0) mc.player.setYRot(mc.player.getYRot() + SPIN);
            if (!DEMO.isEmpty()) demo(mc);
            if (++stageTicks % 100 == 0) line("유지(" + HOLD + "): " + mc.getFps() + " FPS");
            return;
        }
        if (stage >= ROUNDS * 2) return;
        stageTicks++;
        if (stageTicks > WARM && stageTicks % 20 == 0) samples.add(mc.getFps());
        if (stageTicks >= WARM + MEASURE) {
            boolean on = stage % 2 == 1;
            double avg = samples.stream().mapToInt(Integer::intValue).average().orElse(0);
            sum[on ? 1 : 0] += avg;
            count[on ? 1 : 0]++;
            line(String.format("%d회차 최적화 %s: 평균 %.1f FPS %s", stage / 2 + 1, on ? "켬" : "끔", avg, samples));
            samples.clear();
            stage++;
            stageTicks = 0;
            if (stage < ROUNDS * 2) set(mc, stage % 2 == 1);
            else finish(mc);
        }
    }

    /** 최적화 전체를 끄거나 켬 (FPS 부스트 포함) */
    private static void set(Minecraft mc, boolean on) {
        Perf.benchOff = !on;
        Damoon.tick();
        Damoon.platform.applyFpsBoost(on && Cfg.on("fpsboost"));
    }

    /** 프로파일링용: 한 상태(on/off)로 계속 유지 */
    private static final String HOLD = System.getProperty("damoon.bench.hold");
    /** 유지 모드에서 기능 시연 (화면 확인용): block, fire, hurt, freelook, glow, sneak, armor, eat 를 쉼표로 */
    private static final String DEMO = System.getProperty("damoon.bench.demo", "");
    private static boolean demoTurned;
    /** 유지 모드에서 틱마다 카메라를 돌릴 각도 (모션 블러 확인용) */
    private static final float SPIN = Float.parseFloat(System.getProperty("damoon.bench.spin", "0"));

    /** 매번 같은 조건: 낮 12시로 고정, 맑은 날씨, 몹 생성 끄기, 서버가 만든 몹 치우기 (서버 스레드에서) */
    private static void freezeWorld(Minecraft mc) {
        net.minecraft.server.MinecraftServer server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            for (net.minecraft.server.level.ServerLevel l : server.getAllLevels()) {
//#if MC < 1.21.11
                l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, server);
                l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE).set(false, server);
                l.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, server);
//#else
                l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME, false, server);
                l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER, false, server);
                l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS, false, server);
//#endif
                l.setDayTime(6000);
                l.setWeatherParameters(1000000, 0, false, false);
                java.util.List<Entity> mobs = new ArrayList<>();
                for (Entity e : l.getAllEntities()) if (e instanceof net.minecraft.world.entity.Mob) mobs.add(e);
                for (Entity e : mobs) e.discard();
            }
        });
    }

    private static void look(Minecraft mc) {
        mc.player.setYRot(0);
        mc.player.setXRot(8);
    }

    /** 기능 시연: 칼 막기 + 블록히트, 불 붙기, 맞는 흔들림, 자유 시점 */
    private static void demo(Minecraft mc) {
        var p = mc.player;
        if (DEMO.contains("block")) {
//#if MC < 1.21.5
            if (!p.getMainHandItem().is(Items.DIAMOND_SWORD)) p.getInventory().setItem(p.getInventory().selected, new ItemStack(Items.DIAMOND_SWORD));
//#else
            if (!p.getMainHandItem().is(Items.DIAMOND_SWORD)) p.getInventory().setItem(p.getInventory().getSelectedSlot(), new ItemStack(Items.DIAMOND_SWORD));
//#endif
            mc.options.keyUse.setDown(true);
            if (stageTicks % 6 == 0) p.swing(InteractionHand.MAIN_HAND);
        }
        if (DEMO.contains("fire")) p.setRemainingFireTicks(100);
        if (DEMO.contains("glow") && stageTicks == 0) {
            // 앞쪽 4칸에 빛나는 소 (외곽선 확인용)
            var server = mc.getSingleplayerServer();
            String cmd = String.format(java.util.Locale.ROOT, "summon minecraft:cow %.1f %.1f %.1f {Glowing:1b,NoAI:1b}", p.getX(), p.getY(), p.getZ() + 4);
            if (server != null) server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd));
        }
        if (DEMO.contains("sneak")) {
            // 웅크리기 키를 1.5초 누르고 1.5초 떼기를 반복, 땅을 비스듬히 내려다봄 (화면 높이 변화 측정용)
            if (stageTicks == 0) { p.setXRot(30); p.setYRot(0); }
            mc.options.keyShift.setDown(stageTicks % 60 < 30);
            if (stageTicks % 60 == 25 || stageTicks % 60 == 55) {
                var cam = mc.gameRenderer.getMainCamera();
                String hit = mc.hitResult == null ? "-" : String.format(java.util.Locale.ROOT, "%.3f", mc.hitResult.getLocation().y - p.getY());
                line(String.format(java.util.Locale.ROOT, "웅크리기 %s: 화면 눈높이 %.3f, 조준점 높이 %s",
//#if MC < 1.21.9
                        stageTicks % 60 == 25 ? "앉음" : "섬", cam.getPosition().y - p.getY(), hit));
//#else
                        stageTicks % 60 == 25 ? "앉음" : "섬", cam.position().y - p.getY(), hit));
//#endif
            }
        }
        if (DEMO.contains("armor")) {
            if (stageTicks == 0) command(mc, "item replace entity @a armor.head with diamond_helmet",
                    "item replace entity @a armor.chest with diamond_chestplate",
                    "item replace entity @a armor.legs with iron_leggings", "item replace entity @a armor.feet with golden_boots");
            mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        }
        if (DEMO.contains("eat")) {
            // 황금 사과를 먹으면서 왼쪽 클릭 (먹는 중 휘두르기)
            if (stageTicks == 0) command(mc, "item replace entity @a weapon.mainhand with golden_apple 64");
            mc.options.keyUse.setDown(true);
            if (stageTicks % 5 == 0) net.minecraft.client.KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.Type.MOUSE.getOrCreate(0));
        }
        // 다문 메뉴의 1.7 애니메이션 설정 화면 열기 (글자 확인용)
        if (DEMO.contains("menu") && stageTicks == 20) Damoon.open(new net.damoon.core.common.ui.MenuUi(net.damoon.core.common.Modules.get("oldanim")), null);
        if (DEMO.contains("hurt") && stageTicks % 12 == 0) p.animateHurt(0);
        if (DEMO.contains("freelook")) {
            DamoonCore.freelookKey.setDown(true);
            if (!demoTurned && Freelook.active()) demoTurned = Freelook.turn(400, 0);
        }
    }

    /** 내 싱글 월드 서버에서 명령 실행 (시연용) */
    private static void command(Minecraft mc, String... cmds) {
        var server = mc.getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            for (String c : cmds) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), c);
        });
    }

    private static void scene(Minecraft mc) {
        mc.player.setYRot(0);
        mc.player.setXRot(8);
        ClientLevel level = mc.level;
        double px = mc.player.getX(), pz = mc.player.getZ();
        int id = -100000;
        EntityType<?>[] types = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW, EntityType.SHEEP, EntityType.CREEPER};
        int mobs = 0, items = 0, chests = 0;
        for (int i = 0; i < 700; i++) {
            double[] p = around(px, pz, 6, 110);
//#if MC < 1.21.2
            Entity e = types[i % types.length].create(level);
//#else
            Entity e = types[i % types.length].create(level, EntitySpawnReason.COMMAND);
//#endif
            if (e == null) continue;
            place(level, e, p[0], p[1]);
            e.setId(id--);
            level.addEntity(e);
            mobs++;
        }
        for (int i = 0; i < 600; i++) {
            double[] p = around(px, pz, 4, 60);
            ItemEntity e = new ItemEntity(level, p[0], 0, p[1], new ItemStack(i % 2 == 0 ? Items.DIAMOND_SWORD : Items.GOLDEN_APPLE));
            place(level, e, p[0], p[1]);
            e.setNoGravity(true);
            e.setId(id--);
            level.addEntity(e);
            items++;
        }
        for (int i = 0; i < 500; i++) {
            double[] p = around(px, pz, 8, 70);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) p[0], (int) p[1]);
            if (level.setBlock(new BlockPos((int) p[0], y, (int) p[1]), Blocks.CHEST.defaultBlockState(), 3)) chests++;
        }
        line("장면: 몹 " + mobs + ", 아이템 " + items + ", 상자 " + chests + ", 파티클 틱마다 300개 (" + Damoon.platform.mcVersion() + ")");
    }

    private static void place(ClientLevel level, Entity e, double x, double z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z);
        e.setPos(x, y, z);
        e.setYRot(RANDOM.nextFloat() * 360);
    }

    private static double[] around(double px, double pz, double min, double max) {
        double a = RANDOM.nextDouble() * Math.PI * 2, r = min + RANDOM.nextDouble() * (max - min);
        return new double[]{px + Math.cos(a) * r, pz + Math.sin(a) * r};
    }

    private static void particles(Minecraft mc) {
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        for (int i = 0; i < 300; i++) {
            double[] p = around(px, pz, 2, 40);
            mc.particleEngine.createParticle(i % 3 == 0 ? ParticleTypes.FLAME : i % 3 == 1 ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.CLOUD,
                    p[0], py + RANDOM.nextDouble() * 6, p[1], 0, 0.02, 0);
        }
    }

    private static void line(String s) {
        Damoon.log("[다문 성능 측정] " + s, null);
        report.append(s).append('\n');
    }

    private static void finish(Minecraft mc) {
        double off = sum[0] / Math.max(1, count[0]), on = sum[1] / Math.max(1, count[1]);
        line(String.format("결과: 최적화 끔 %.1f FPS → 켬 %.1f FPS (%.2f배)", off, on, off > 0 ? on / off : 0));
        try (Writer w = new OutputStreamWriter(new FileOutputStream(new File(Damoon.platform.configDir(), "damoon-bench.txt")), StandardCharsets.UTF_8)) {
            w.write(report.toString());
        } catch (Exception e) {
            Damoon.log("측정 결과를 저장하지 못함", e);
        }
        if (Boolean.getBoolean("damoon.bench.quit")) mc.stop();
    }
}
//#else
import net.minecraft.client.Minecraft;

/** 성능 측정 도구는 1.20.2~1.21.11 에서만 (측정용, 게임 기능 아님) */
final class Bench {
    static void init() {}
    static void tick(Minecraft mc) {}
}
//#endif
