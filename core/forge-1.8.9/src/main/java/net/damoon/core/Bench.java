package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.damoon.core.common.Perf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.settings.KeyBinding;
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
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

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
    private static final int WARM = 80, MEASURE = 200, ROUNDS = 3;
    /** 첫 구간 앞에 더 기다릴 틱 (청크·셰이더 로딩이 끝나도록) */
    private static final int FIRST_WARM = 300;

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

    /** 프로파일링용: 한 상태(on/off)로 계속 유지 */
    private static final String HOLD = System.getProperty("damoon.bench.hold");
    /** 유지 모드에서 기능 시연 (화면 확인용): block, fire, hurt, freelook, sneak, armor 를 쉼표로 */
    private static final String DEMO = System.getProperty("damoon.bench.demo", "");
    private static boolean demoTurned;
    /** 유지 모드에서 틱마다 카메라를 돌릴 각도 (모션 블러 확인용) */
    private static final float SPIN = Float.parseFloat(System.getProperty("damoon.bench.spin", "0"));
    private static int menuTicks;
    private static boolean joined;

    static void tick(Minecraft mc) {
        if (!ENABLED) return;
        if (mc.theWorld == null) {
            // 측정용 월드(시드 고정)를 자동으로 만들거나 열어서 매번 같은 곳에서 잼
            if (!joined && mc.currentScreen != null && ++menuTicks > 60) {
                joined = true;
                WorldSettings ws = new WorldSettings(20261208L, WorldSettings.GameType.CREATIVE, true, false, WorldType.DEFAULT);
                ws.enableCommands();
                mc.launchIntegratedServer("damoon-bench", "damoon-bench", ws);
            }
            return;
        }
        if (mc.thePlayer == null) return;
        // 가상 화면에서는 창이 늘 초점을 잃은 상태라, 일시정지 메뉴가 뜨지 않게 함
        mc.gameSettings.pauseOnLostFocus = false;
        if (mc.currentScreen != null && !DEMO.contains("menu")) mc.displayGuiScreen(null);
        ticks++;
        if (stage >= 0 && stage < ROUNDS * 2 && DEMO.isEmpty()) particles(mc);
        if (stage == -1) {
            if (ticks == 40) freezeWorld(mc);
            if (ticks < 200) return;
            if (DEMO.isEmpty()) scene(mc);
            else look(mc);
            stage = 0;
            stageTicks = HOLD == null ? -FIRST_WARM : 0;
            set(HOLD != null && HOLD.equals("on"));
            return;
        }
        if (HOLD != null) {
            if (SPIN != 0) {
                mc.thePlayer.prevRotationYaw = mc.thePlayer.rotationYaw;
                mc.thePlayer.rotationYaw += SPIN;
            }
            if (!DEMO.isEmpty()) demo(mc);
            if (++stageTicks % 100 == 0) line("유지(" + HOLD + "): " + Minecraft.getDebugFPS() + " FPS");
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

    /** 매번 같은 조건: 낮 12시로 고정, 맑은 날씨, 몹 생성 끄기, 서버가 만든 몹 치우기 (서버 스레드에서) */
    private static void freezeWorld(final Minecraft mc) {
        final net.minecraft.server.integrated.IntegratedServer server = mc.getIntegratedServer();
        if (server == null) return;
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                for (net.minecraft.world.WorldServer ws : server.worldServers) {
                    ws.getGameRules().setOrCreateGameRule("doDaylightCycle", "false");
                    ws.getGameRules().setOrCreateGameRule("doMobSpawning", "false");
                    ws.setWorldTime(6000);
                    ws.getWorldInfo().setRaining(false);
                    ws.getWorldInfo().setThundering(false);
                    ws.getWorldInfo().setCleanWeatherTime(1000000);
                    for (Entity e : new ArrayList<Entity>(ws.loadedEntityList)) {
                        if (e instanceof net.minecraft.entity.EntityLiving) e.setDead();
                    }
                }
            }
        });
    }

    private static void look(Minecraft mc) {
        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0;
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 8;
    }

    /** 기능 시연: 칼 막기 + 블록히트, 불 붙기, 맞는 흔들림, 자유 시점 */
    private static void demo(Minecraft mc) {
        EntityPlayerSP p = mc.thePlayer;
        if (DEMO.contains("block")) {
            // 서버 쪽 인벤토리에도 넣어야 서버가 빈손으로 되돌리지 않음
            if (stageTicks == 0) {
                final net.minecraft.server.integrated.IntegratedServer server = mc.getIntegratedServer();
                if (server != null) server.addScheduledTask(new Runnable() {
                    @Override
                    public void run() {
                        for (Object o : server.getConfigurationManager().playerEntityList) {
                            net.minecraft.entity.player.EntityPlayerMP pl = (net.minecraft.entity.player.EntityPlayerMP) o;
                            pl.inventory.setInventorySlotContents(pl.inventory.currentItem, new ItemStack(Items.diamond_sword));
                        }
                    }
                });
            }
            if (p.getCurrentEquippedItem() == null) p.inventory.mainInventory[p.inventory.currentItem] = new ItemStack(Items.diamond_sword);
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
            if (stageTicks % 6 == 0) p.swingItem();
        }
        if (DEMO.contains("fire")) p.setFire(5);
        if (DEMO.contains("sneak")) {
            // 웅크리기 키를 1.5초 누르고 1.5초 떼기를 반복, 땅을 비스듬히 내려다봄 (화면 높이 변화 측정용)
            if (stageTicks == 0) { p.rotationPitch = p.prevRotationPitch = 30; p.rotationYaw = p.prevRotationYaw = 0; }
            KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), stageTicks % 60 < 30);
            if (stageTicks % 60 == 25 || stageTicks % 60 == 55) {
                line(String.format(java.util.Locale.ROOT, "웅크리기 %s: 화면 눈높이 %.3f (원래 %.3f)",
                        stageTicks % 60 == 25 ? "앉음" : "섬", OldSneak.eyeHeight(p), p.getEyeHeight()));
            }
        }
        if (DEMO.contains("armor")) {
            if (stageTicks == 0) {
                final net.minecraft.server.integrated.IntegratedServer server = mc.getIntegratedServer();
                if (server != null) server.addScheduledTask(new Runnable() {
                    @Override
                    public void run() {
                        for (Object o : server.getConfigurationManager().playerEntityList) {
                            net.minecraft.entity.player.EntityPlayerMP pl = (net.minecraft.entity.player.EntityPlayerMP) o;
                            pl.inventory.armorInventory[0] = new ItemStack(Items.golden_boots);
                            pl.inventory.armorInventory[1] = new ItemStack(Items.iron_leggings);
                            pl.inventory.armorInventory[2] = new ItemStack(Items.diamond_chestplate);
                            pl.inventory.armorInventory[3] = new ItemStack(Items.diamond_helmet);
                        }
                    }
                });
            }
            mc.gameSettings.thirdPersonView = 2;
        }
        // 다문 메뉴의 1.7 애니메이션 설정 화면 열기 (글자 확인용)
        if (DEMO.contains("menu") && stageTicks == 20) Damoon.open(new net.damoon.core.common.ui.MenuUi(net.damoon.core.common.Modules.get("oldanim")), null);
        if (DEMO.contains("hurt") && stageTicks % 12 == 0) p.performHurtAnimation();
        if (DEMO.contains("freelook")) {
            KeyBinding.setKeyBindState(DamoonCore.freelookKey.getKeyCode(), true);
            if (!demoTurned && Freelook.active()) demoTurned = Freelook.turn(400, 0);
        }
    }

    private static void scene(Minecraft mc) {
        WorldClient w = mc.theWorld;
        mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0;
        mc.thePlayer.rotationPitch = mc.thePlayer.prevRotationPitch = 8;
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
