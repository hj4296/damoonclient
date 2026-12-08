package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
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
    private static final int WARM = 80, MEASURE = 200, ROUNDS = 2;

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
        if (mc.screen != null) mc.setScreen(null);
        ticks++;
        if (stage >= 0 && stage < ROUNDS * 2) particles(mc);
        if (stage == -1) {
            if (ticks < 200) return;
            scene(mc);
            stage = 0;
            stageTicks = 0;
            set(mc, false);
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

    private static void scene(Minecraft mc) {
        ClientLevel level = mc.level;
        double px = mc.player.getX(), pz = mc.player.getZ();
        int id = -100000;
        EntityType<?>[] types = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.COW, EntityType.SHEEP, EntityType.CREEPER};
        int mobs = 0, items = 0, chests = 0;
        for (int i = 0; i < 700; i++) {
            double[] p = around(px, pz, 6, 110);
            Entity e = types[i % types.length].create(level, EntitySpawnReason.COMMAND);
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
