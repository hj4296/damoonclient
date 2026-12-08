package net.damoon.core;

import net.damoon.core.common.Occlusion;
import net.damoon.core.common.Perf;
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
import net.damoon.core.mixin.LivingAccessor;

/** 다문 최적화 (1.21.1): 가려진 것 숨기기 · 안 보이는 엔티티 쉬게 하기 연결 */
public final class Culling {
    private Culling() {}

    /** 엔티티 종류: 0 = 몹, 1 = 아이템·경험치·그림 등, 2 = 다른 플레이어, -1 = 건드리지 않음 */
    public static int kind(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (e == mc.getCameraEntity() || e == mc.player || e.isCurrentlyGlowing()) return -1;
        if (mc.player != null && (e.hasPassenger(mc.player) || mc.player.getVehicle() == e)) return -1;
        if (e instanceof Player) return 2;
        if (e instanceof EnderDragon || e instanceof WitherBoss) return -1;
        if (e instanceof LivingEntity) return 0;
        if (e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof HangingEntity) return 1;
        return -1;
    }

    /** 틱마다: 카메라 위치와 가려짐 계산 스레드에 넘길 목록 */
    public static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        Camera cam = mc.gameRenderer.getMainCamera();
        if (level == null || cam == null || !cam.isInitialized()) {
            Occlusion.clear();
            return;
        }
        if (!Perf.occlusion) return;
        Vec3 c = cam.getPosition();
        Occlusion.camera(c.x, c.y, c.z);
        Occlusion.begin();
        if (Perf.occludeEntities) {
            for (Entity e : level.entitiesForRendering()) {
                int k = kind(e);
                // 플레이어·이름 붙은 몹은 벽 너머 이름이 보여야 해서 빼 둠
                if (k != 0 && k != 1 || e.hasCustomName()) continue;
                if (Perf.cullEntity(k, e.distanceToSqr(c))) continue;
                AABB b = e.getBoundingBox();
                Occlusion.add(e, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
            }
        }
        if (Perf.occludeBlockEntities) {
            int r = 6;
            int pcx = ((int) Math.floor(c.x)) >> 4, pcz = ((int) Math.floor(c.z)) >> 4;
            for (int cx = pcx - r; cx <= pcx + r; cx++) {
                for (int cz = pcz - r; cz <= pcz + r; cz++) {
                    LevelChunk ch = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (ch == null) continue;
                    for (BlockEntity be : ch.getBlockEntities().values()) {
                        if (be instanceof BeaconBlockEntity || be instanceof TheEndGatewayBlockEntity) continue;
                        BlockPos p = be.getBlockPos();
                        double dx = p.getX() + 0.5 - c.x, dy = p.getY() + 0.5 - c.y, dz = p.getZ() + 0.5 - c.z;
                        double d2 = dx * dx + dy * dy + dz * dz;
                        if (d2 > 96 * 96 || Perf.cullBlockEntity(d2)) continue;
                        Occlusion.add(be, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
                    }
                }
            }
        }
        Occlusion.commit(new Blocks(level));
    }

    /** 안 그리는 몹·아이템은 틱을 쉼 (8틱에 한 번은 움직이고, 서버가 보낸 위치로는 바로 옮겨 둠) */
    public static boolean skipTick(Entity e) {
        if (!Perf.tickCull || (e.tickCount & 7) == 0) return false;
        if (e.isVehicle() || e.isPassenger()) return false;
        int k = kind(e);
        if (k != 0 && k != 1) return false;
        Minecraft mc = Minecraft.getInstance();
        Camera cam = mc.gameRenderer.getMainCamera();
        if (cam == null || !cam.isInitialized()) return false;
        boolean skip = Perf.cullEntity(k, e.distanceToSqr(cam.getPosition())) || Perf.occludeEntities && Occlusion.hidden(e);
        if (!skip) return false;
        if (e instanceof LivingEntity) {
            LivingAccessor a = (LivingAccessor) e;
            if (a.damoon$getLerpSteps() > 0) {
                e.setPos(a.damoon$getLerpX(), a.damoon$getLerpY(), a.damoon$getLerpZ());
                e.setYRot((float) a.damoon$getLerpYRot());
                e.setXRot((float) a.damoon$getLerpXRot());
                a.damoon$setLerpSteps(0);
            }
        }
        return true;
    }

    /** 가려짐 계산 스레드에서 블록 읽기 (마지막 청크를 기억해서 빠르게) */
    private static final class Blocks implements Occlusion.Blocks {
        private final ClientLevel level;
        private final int minY, maxY;
        private LevelChunk chunk;
        private int cx = Integer.MIN_VALUE, cz = Integer.MIN_VALUE;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        Blocks(ClientLevel level) {
            this.level = level;
            this.minY = level.getMinBuildHeight();
            this.maxY = level.getMaxBuildHeight();
        }

        @Override
        public boolean opaque(int x, int y, int z) {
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
            return st.canOcclude() && st.isSolidRender(level, pos.set(x, y, z));
        }
    }
}
