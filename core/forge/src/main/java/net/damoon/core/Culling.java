package net.damoon.core;

import net.damoon.core.common.Occlusion;
import net.damoon.core.common.Perf;
import net.damoon.core.mixin.LivingAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.EntityDragon;
import net.minecraft.entity.boss.EntityWither;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.EntityHanging;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityBeacon;
import net.minecraft.tileentity.TileEntityEndPortal;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

/** 다문 최적화 (1.8.9): 가려진 것 숨기기 · 안 보이는 엔티티 쉬게 하기 연결 */
public final class Culling {
    private Culling() {}

    /** 엔티티 종류: 0 = 몹, 1 = 아이템·경험치·그림 등, 2 = 다른 플레이어, -1 = 건드리지 않음 */
    public static int kind(Entity e) {
        int tick = Perf.tick;
        EntityKind c = (EntityKind) e;
        int k = c.damoon$cachedKind(tick);
        if (k == Integer.MIN_VALUE) {
            k = computeKind(e);
            c.damoon$storeKind(tick, k);
        }
        return k;
    }

    private static int computeKind(Entity e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e == mc.getRenderViewEntity() || e == mc.thePlayer) return -1;
//#if MC >= 1.9
        if (mc.thePlayer != null && e.isRidingOrBeingRiddenBy(mc.thePlayer)) return -1;
//#else
        if (mc.thePlayer != null && (e.riddenByEntity == mc.thePlayer || mc.thePlayer.ridingEntity == e)) return -1;
//#endif
        if (e instanceof EntityPlayer) return 2;
        if (e instanceof EntityDragon || e instanceof EntityWither) return -1;
        if (e instanceof EntityLivingBase) return 0;
        if (e instanceof EntityItem || e instanceof EntityXPOrb || e instanceof EntityHanging) return 1;
        return -1;
    }

    /** 틱마다: 가려짐 계산 스레드에 넘길 목록 */
    public static void tick(Minecraft mc) {
        WorldClient w = mc.theWorld;
        Entity view = mc.getRenderViewEntity();
        if (w == null || view == null) {
            Occlusion.clear();
            return;
        }
        if (!Perf.occlusion) return;
        Occlusion.begin();
        if (Perf.occludeEntities) {
            for (Entity e : w.loadedEntityList) {
                int k = kind(e);
                // 플레이어·이름 붙은 몹은 벽 너머 이름이 보여야 해서 빼 둠
                if (k != 0 && k != 1) continue;
                if (Perf.cullEntity(k, e.getDistanceSqToEntity(view)) || ((EntityKind) e).damoon$named(Perf.tick)) continue;
                AxisAlignedBB b = e.getEntityBoundingBox();
                if (b != null) Occlusion.add(e, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
            }
        }
        if (Perf.occludeBlockEntities) {
            for (TileEntity te : w.loadedTileEntityList) {
                if (te instanceof TileEntityBeacon || te instanceof TileEntityEndPortal) continue;
                BlockPos p = te.getPos();
                double d2 = view.getDistanceSq(p);
                if (d2 > 96 * 96 || Perf.cullBlockEntity(d2)) continue;
                Occlusion.add(te, p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1);
            }
        }
        Occlusion.commit(new Blocks(w));
    }

    /** 프레임마다: 진짜 카메라 위치 (3인칭이면 뒤로 물러난 자리) */
    public static void frame(Minecraft mc, float partialTicks) {
        Entity view = mc.getRenderViewEntity();
        if (view == null || !Perf.occlusion) return;
        Vec3 cam = ActiveRenderInfo.projectViewFromEntity(view, partialTicks);
        Occlusion.camera(cam.xCoord, cam.yCoord, cam.zCoord);
    }

    /** 안 그리는 몹·아이템은 틱을 쉼 (8틱에 한 번은 움직이고, 서버가 보낸 위치로는 바로 옮겨 둠) */
    public static boolean skipTick(Entity e) {
        if (!Perf.tickCull || (e.ticksExisted & 7) == 0) return false;
//#if MC >= 1.9
        if (e.isBeingRidden() || e.isRiding()) return false;
//#else
        if (e.riddenByEntity != null || e.ridingEntity != null) return false;
//#endif
        int k = kind(e);
        if (k != 0 && k != 1) return false;
        Entity view = Minecraft.getMinecraft().getRenderViewEntity();
        if (view == null) return false;
        boolean skip = Perf.cullEntity(k, e.getDistanceSqToEntity(view)) || Perf.occludeEntities && Occlusion.hidden(e);
        if (!skip) return false;
        if (e instanceof EntityLivingBase) {
            LivingAccessor a = (LivingAccessor) e;
            if (a.damoon$getIncrements() > 0) {
                e.setPosition(a.damoon$getNewX(), a.damoon$getNewY(), a.damoon$getNewZ());
                e.rotationYaw = (float) a.damoon$getNewYaw();
                e.rotationPitch = (float) a.damoon$getNewPitch();
                a.damoon$setIncrements(0);
            }
        }
        return true;
    }

    /** 가려짐 계산 스레드에서 블록 읽기 (마지막 청크를 기억해서 빠르게) */
    private static final class Blocks implements Occlusion.Blocks {
        private final World world;
        private Chunk chunk;
        private int cx = Integer.MIN_VALUE, cz = Integer.MIN_VALUE;

        Blocks(World world) {
            this.world = world;
        }

        @Override
        public boolean opaque(int x, int y, int z) {
            if (y < 0 || y > 255) return false;
            int px = x >> 4, pz = z >> 4;
            if (chunk == null || px != cx || pz != cz) {
                chunk = world.getChunkProvider().provideChunk(px, pz);
                cx = px;
                cz = pz;
            }
            if (chunk == null || chunk.isEmpty()) return false;
//#if MC >= 1.9
            return chunk.getBlockState(x & 15, y, z & 15).isOpaqueCube();
//#else
            return chunk.getBlock(x & 15, y, z & 15).isOpaqueCube();
//#endif
        }
    }
}
