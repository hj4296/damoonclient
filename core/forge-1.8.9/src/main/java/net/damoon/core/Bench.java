package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntitySkeleton;
import net.minecraft.entity.monster.EntityZombie;
import net.minecraft.entity.passive.EntityCow;
import net.minecraft.entity.passive.EntitySheep;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumParticleTypes;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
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
    private static final List<Integer> samples = new ArrayList<Integer>();
    private static final double[] sum = new double[2];
    private static final int[] count = new int[2];
    private static final StringBuilder report = new StringBuilder();
    private static final Random RANDOM = new Random(42);

    private Bench() {}

    static void init() {
        if (ENABLED) Damoon.log("성능 측정 모드: 월드에 들어가면 자동으로 시작합니다", null);
    }

    static void tick(Minecraft mc) {
        if (!ENABLED || mc.theWorld == null || mc.thePlayer == null) return;
        if (mc.currentScreen != null) mc.displayGuiScreen(null);
        ticks++;
        if (stage >= 0 && stage < ROUNDS * 2) particles(mc);
        if (stage == -1) {
            if (ticks < 200) return;
            scene(mc);
            stage = 0;
            stageTicks = 0;
            set(false);
            return;
        }
        if (stage >= ROUNDS * 2) return;
        stageTicks++;
        if (stageTicks > WARM && stageTicks % 20 == 0) samples.add(Minecraft.getDebugFPS());
        if (stageTicks >= WARM + MEASURE) {
            boolean on = stage % 2 == 1;
            double total = 0;
            for (int s : samples) total += s;
            double avg = samples.isEmpty() ? 0 : total / samples.size();
            sum[on ? 1 : 0] += avg;
            count[on ? 1 : 0]++;
            line(String.format("%d회차 최적화 %s: 평균 %.1f FPS %s", stage / 2 + 1, on ? "켬" : "끔", avg, samples));
            samples.clear();
            stage++;
            stageTicks = 0;
            if (stage < ROUNDS * 2) set(stage % 2 == 1);
            else finish(mc);
        }
    }

    private static void set(boolean on) {
        Perf.benchOff = !on;
        Damoon.tick();
        Damoon.platform.applyFpsBoost(on && Cfg.on("fpsboost"));
    }

    private static void scene(Minecraft mc) {
        WorldClient w = mc.theWorld;
        double px = mc.thePlayer.posX, pz = mc.thePlayer.posZ;
        int id = -100000, mobs = 0, items = 0, chests = 0;
        for (int i = 0; i < 700; i++) {
            double[] p = around(px, pz, 6, 110);
            Entity e;
            switch (i % 5) {
                case 0: e = new EntityZombie(w); break;
                case 1: e = new EntitySkeleton(w); break;
                case 2: e = new EntityCow(w); break;
                case 3: e = new EntitySheep(w); break;
                default: e = new EntityCreeper(w); break;
            }
            place(w, e, p[0], p[1]);
            w.addEntityToWorld(id--, e);
            mobs++;
        }
        for (int i = 0; i < 600; i++) {
            double[] p = around(px, pz, 4, 60);
            EntityItem e = new EntityItem(w, p[0], 0, p[1], new ItemStack(i % 2 == 0 ? Items.diamond_sword : Items.golden_apple));
            place(w, e, p[0], p[1]);
            e.motionX = e.motionY = e.motionZ = 0;
            w.addEntityToWorld(id--, e);
            items++;
        }
        for (int i = 0; i < 500; i++) {
            double[] p = around(px, pz, 8, 70);
            BlockPos top = w.getHeight(new BlockPos((int) p[0], 0, (int) p[1]));
            if (w.setBlockState(top, Blocks.chest.getDefaultState(), 3)) chests++;
        }
        line("장면: 몹 " + mobs + ", 아이템 " + items + ", 상자 " + chests + ", 파티클 틱마다 300개 (1.8.9)");
    }

    private static void place(WorldClient w, Entity e, double x, double z) {
        BlockPos top = w.getHeight(new BlockPos((int) x, 0, (int) z));
        e.setLocationAndAngles(x, top.getY(), z, RANDOM.nextFloat() * 360, 0);
    }

    private static double[] around(double px, double pz, double min, double max) {
        double a = RANDOM.nextDouble() * Math.PI * 2, r = min + RANDOM.nextDouble() * (max - min);
        return new double[]{px + Math.cos(a) * r, pz + Math.sin(a) * r};
    }

    private static void particles(Minecraft mc) {
        double px = mc.thePlayer.posX, py = mc.thePlayer.posY, pz = mc.thePlayer.posZ;
        for (int i = 0; i < 300; i++) {
            double[] p = around(px, pz, 2, 40);
            EnumParticleTypes t = i % 3 == 0 ? EnumParticleTypes.FLAME : i % 3 == 1 ? EnumParticleTypes.VILLAGER_HAPPY : EnumParticleTypes.CLOUD;
            mc.effectRenderer.spawnEffectParticle(t.getParticleID(), p[0], py + RANDOM.nextDouble() * 6, p[1], 0, 0.02, 0);
        }
    }

    private static void line(String s) {
        Damoon.log("[다문 성능 측정] " + s, null);
        report.append(s).append('\n');
    }

    private static void finish(Minecraft mc) {
        double off = sum[0] / Math.max(1, count[0]), on = sum[1] / Math.max(1, count[1]);
        line(String.format("결과: 최적화 끔 %.1f FPS → 켬 %.1f FPS (%.2f배)", off, on, off > 0 ? on / off : 0));
        Writer w = null;
        try {
            w = new OutputStreamWriter(new FileOutputStream(new File(Damoon.platform.configDir(), "damoon-bench.txt")), "UTF-8");
            w.write(report.toString());
        } catch (Exception e) {
            Damoon.log("측정 결과를 저장하지 못함", e);
        } finally {
            if (w != null) try { w.close(); } catch (Exception ignored) {}
        }
        if (Boolean.getBoolean("damoon.bench.quit")) mc.shutdown();
    }
}
