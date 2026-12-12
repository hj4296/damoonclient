package net.damoon.iridium.cull;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.Stats;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.TheEndGatewayBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 가려진 것 숨기기: 따로 도는 스레드가 카메라에서 몹·아이템·상자 등의 가운데와 꼭짓점까지 블록 사이로 광선을 쏴서,
 * 모든 광선이 꽉 찬 블록에 막히면 "가려짐" 표시를 함. 그리는 쪽은 표시만 보고 건너뜀 (렌더 스레드는 기다리지 않음).
 * EntityCulling 모드나 다문 코어(같은 기능)가 있으면 그쪽에 맡기고 쉼.
 */
public final class Occlusion {
    private Occlusion() {}

    public static final boolean YIELD = FabricLoader.getInstance().isModLoaded("entityculling") || FabricLoader.getInstance().isModLoaded("damoon");

    private record Target(Cullable obj, double x0, double y0, double z0, double x1, double y1, double z1) {}

    /** 목록을 만든 틱 번호 */
    private static volatile int listTick;
    private static int tickCounter;

    private static final double MAX_DIST2 = 160 * 160;

    private static volatile Target[] targets = new Target[0];
    private static volatile ClientLevel level;
    private static volatile double camX, camY, camZ;
    private static volatile boolean running;
    private static final List<Target> building = new ArrayList<>();
    private static Thread thread;

    public static boolean active() {
        return !YIELD && IridiumConfig.INSTANCE.occlusionActive();
    }

    /** 렌더 쪽: 이번 프레임에 건너뛸지 */
    public static boolean hidden(Object o) {
        if (!active() || !(o instanceof Cullable c) || !c.iridium$hidden()) return false;
        // 목록에서 빠진 지 오래된 것(이름이 붙었거나 멀어진 것 등)은 보임으로 침
        return tickCounter - c.iridium$cullTick() <= 5;
    }

    /** 틱마다(메인 스레드): 대상 목록과 카메라 위치를 계산 스레드에 넘김 */
    public static void tick(Minecraft mc) {
        ClientLevel lvl = mc.level;
        Camera cam = mc.gameRenderer.getMainCamera();
        tickCounter++;
        if (lvl == null || !cam.isInitialized() || !active()) {
            targets = new Target[0];
            level = null;
            return;
        }
        Vec3 c = cam.position();
        camX = c.x;
        camY = c.y;
        camZ = c.z;
        building.clear();
        for (Entity e : lvl.entitiesForRendering()) {
            if (!cullableEntity(mc, e)) continue;
            if (e.distanceToSqr(c) > MAX_DIST2) continue;
            AABB b = e.getBoundingBox();
            building.add(new Target((Cullable) e, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ));
        }
        int r = Math.min(mc.options.getEffectiveRenderDistance(), 8);
        int pcx = ((int) Math.floor(c.x)) >> 4, pcz = ((int) Math.floor(c.z)) >> 4;
        for (int cx = pcx - r; cx <= pcx + r; cx++) {
            for (int cz = pcz - r; cz <= pcz + r; cz++) {
                LevelChunk ch = lvl.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    // 멀리서 보이게 만든 것(신호기 빛줄기, 엔드 관문)은 건드리지 않음
                    if (be instanceof BeaconBlockEntity || be instanceof TheEndGatewayBlockEntity) continue;
                    BlockPos p = be.getBlockPos();
                    building.add(new Target((Cullable) be, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1));
                }
            }
        }
        targets = building.toArray(new Target[0]);
        building.clear();
        listTick = tickCounter;
        level = lvl;
        if (thread == null) {
            running = true;
            thread = new Thread(Occlusion::loop, "Iridium Occlusion");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            thread.start();
        }
    }

    /** 몹·아이템·경험치·그림 등만. 플레이어·이름 붙은 몹(벽 너머 이름표)·보스·발광·내가 탄 것은 제외 */
    private static boolean cullableEntity(Minecraft mc, Entity e) {
        if (e == mc.getCameraEntity() || e == mc.player || e.isCurrentlyGlowing() || e.hasCustomName()) return false;
        if (e instanceof Player || e instanceof EnderDragon || e instanceof WitherBoss) return false;
        if (mc.player != null && (e.hasPassenger(mc.player) || mc.player.getVehicle() == e)) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof HangingEntity;
    }

    private static void loop() {
        Blocks blocks = new Blocks();
        while (running) {
            long start = System.nanoTime();
            int hidden = 0;
            try {
                Target[] ts = targets;
                ClientLevel lvl = level;
                if (lvl != null && ts.length > 0) {
                    blocks.reset(lvl);
                    hidden = pass(blocks, ts);
                }
            } catch (Throwable ignored) {
                // 다음 바퀴에 다시 계산
            }
            Stats.occluded = hidden;
            long took = (System.nanoTime() - start) / 1_000_000L;
            try {
                // 1초에 최대 약 40번 (계산이 오래 걸리면 쉬는 시간을 줄임)
                Thread.sleep(Math.max(4, 25 - took));
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static int pass(Blocks b, Target[] ts) {
        double cx = camX, cy = camY, cz = camZ;
        int tick = listTick;
        boolean camInside = b.opaque(floor(cx), floor(cy), floor(cz));
        int n = 0;
        for (Target t : ts) {
            boolean hidden = false;
            if (!camInside) {
                try {
                    hidden = !visible(b, t, cx, cy, cz);
                } catch (Throwable e) {
                    hidden = false;
                }
            }
            if (hidden) n++;
            t.obj().iridium$setCull(hidden, tick);
        }
        return n;
    }

    private static boolean visible(Blocks b, Target t, double cx, double cy, double cz) {
        // 상자 안이나 바로 옆이면 보임
        double m = 1.5;
        if (cx > t.x0() - m && cx < t.x1() + m && cy > t.y0() - m && cy < t.y1() + m && cz > t.z0() - m && cz < t.z1() + m) return true;
        double mx = (t.x0() + t.x1()) / 2, my = (t.y0() + t.y1()) / 2, mz = (t.z0() + t.z1()) / 2;
        if (ray(b, cx, cy, cz, mx, my, mz)) return true;
        // 꼭짓점 8개 (살짝 안쪽)
        double e = 0.05;
        double ax = t.x0() + e, bx = t.x1() - e, ay = t.y0() + e, by = t.y1() - e, az = t.z0() + e, bz = t.z1() - e;
        return ray(b, cx, cy, cz, ax, by, az) || ray(b, cx, cy, cz, bx, by, bz)
                || ray(b, cx, cy, cz, bx, by, az) || ray(b, cx, cy, cz, ax, by, bz)
                || ray(b, cx, cy, cz, ax, ay, az) || ray(b, cx, cy, cz, bx, ay, bz)
                || ray(b, cx, cy, cz, bx, ay, az) || ray(b, cx, cy, cz, ax, ay, bz);
    }

    /** 칸 단위 광선 (DDA): 끝 칸에 닿기 전에 꽉 찬 블록을 만나면 false */
    private static boolean ray(Blocks b, double sx, double sy, double sz, double ex, double ey, double ez) {
        int x = floor(sx), y = floor(sy), z = floor(sz);
        int tx = floor(ex), ty = floor(ey), tz = floor(ez);
        int steps = Math.abs(tx - x) + Math.abs(ty - y) + Math.abs(tz - z);
        if (steps == 0) return true;
        double dx = ex - sx, dy = ey - sy, dz = ez - sz;
        int stepX = dx > 0 ? 1 : dx < 0 ? -1 : 0;
        int stepY = dy > 0 ? 1 : dy < 0 ? -1 : 0;
        int stepZ = dz > 0 ? 1 : dz < 0 ? -1 : 0;
        double inf = Double.POSITIVE_INFINITY;
        double tDx = stepX != 0 ? Math.abs(1 / dx) : inf, tDy = stepY != 0 ? Math.abs(1 / dy) : inf, tDz = stepZ != 0 ? Math.abs(1 / dz) : inf;
        double tMx = stepX > 0 ? (x + 1 - sx) * tDx : stepX < 0 ? (sx - x) * tDx : inf;
        double tMy = stepY > 0 ? (y + 1 - sy) * tDy : stepY < 0 ? (sy - y) * tDy : inf;
        double tMz = stepZ > 0 ? (z + 1 - sz) * tDz : stepZ < 0 ? (sz - z) * tDz : inf;
        for (int i = 0; i < steps; i++) {
            if (tMx < tMy && tMx < tMz) {
                x += stepX;
                tMx += tDx;
            } else if (tMy < tMz) {
                y += stepY;
                tMy += tDy;
            } else {
                z += stepZ;
                tMz += tDz;
            }
            if (x == tx && y == ty && z == tz) return true;
            if (b.opaque(x, y, z)) return false;
        }
        return true;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }

    /** 계산 스레드에서 블록 읽기 (마지막 청크를 기억해서 빠르게) */
    private static final class Blocks {
        private ClientLevel level;
        private int minY, maxY;
        private LevelChunk chunk;
        private int cx = Integer.MIN_VALUE, cz = Integer.MIN_VALUE;

        void reset(ClientLevel lvl) {
            level = lvl;
            minY = lvl.getMinY();
            maxY = lvl.getMaxY();
            chunk = null;
            cx = cz = Integer.MIN_VALUE;
        }

        boolean opaque(int x, int y, int z) {
            if (y < minY || y >= maxY) return false;
            int px = x >> 4, pz = z >> 4;
            if (chunk == null || px != cx || pz != cz) {
                chunk = level.getChunkSource().getChunk(px, pz, ChunkStatus.FULL, false);
                cx = px;
                cz = pz;
            }
            if (chunk == null) return false;
            LevelChunkSection s = chunk.getSection(level.getSectionIndex(y));
            if (s == null || s.hasOnlyAir()) return false;
            BlockState st = s.getBlockState(x & 15, y & 15, z & 15);
            return st.canOcclude() && st.isSolidRender();
        }
    }
}
