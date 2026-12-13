package net.damoon.iridium.terrain;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.mixin.terrain.EntityRendererAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;

/**
 * 지형 가림 버퍼(OcclusionCuller)로 몹·아이템·블록 엔티티를 거름. 같은 프레임의 실제 화면 행렬로 계산하므로
 * 늦게 나타나거나 깜빡이는 일이 없고, 가리개가 "완전히" 덮을 때만 숨기므로 조금이라도 보이면 그림.
 */
public final class DepthCulling {
    private DepthCulling() {}

    public static int entitiesHidden, blockEntitiesHidden, lastEntitiesHidden, lastBlockEntitiesHidden;

    public static void newFrame() {
        lastEntitiesHidden = entitiesHidden;
        lastBlockEntitiesHidden = blockEntitiesHidden;
        entitiesHidden = blockEntitiesHidden = 0;
    }

    private static boolean on() {
        return OcclusionCuller.active() && IridiumConfig.INSTANCE.occlusionActive();
    }

    /** 바닐라 시야 검사를 통과한 엔티티가 지형에 완전히 가려졌는지 */
    public static boolean entityHidden(EntityRenderDispatcher dispatcher, Entity e, double camX, double camY, double camZ) {
        if (!on() || !eligible(e)) return false;
        EntityRenderer<?, ?> renderer = dispatcher.getRenderer(e);
        if (!(renderer instanceof EntityRendererAccessor acc) || !acc.iridium$affectedByCulling(e)) return false;
        AABB box = acc.iridium$cullBox(e);
        if (box.hasNaN() || box.getSize() == 0.0) return false;
        // 바닐라와 같이 반 블록 넓히고, 이번 프레임 사이에 움직인 만큼(보간) 늘림
        box = box.inflate(0.5).expandTowards(e.xOld - e.getX(), e.yOld - e.getY(), e.zOld - e.getZ())
                .expandTowards(e.xo - e.getX(), e.yo - e.getY(), e.zo - e.getZ());
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
        // 그림자 (16블록 안에서만 그려짐): 발밑 블록 윗면까지 포함
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.entityShadows().get() && e.distanceToSqr(camX, camY, camZ) < 16.5 * 16.5) {
            double scale = e instanceof LivingEntity le ? Math.max(1.0, le.getScale()) : 1.0;
            double r = Math.max(e.getBbWidth() * 0.5 + 0.5, acc.iridium$shadowRadius() * scale) + 0.1;
            x0 = Math.min(x0, Math.min(e.getX(), e.xOld) - r);
            x1 = Math.max(x1, Math.max(e.getX(), e.xOld) + r);
            z0 = Math.min(z0, Math.min(e.getZ(), e.zOld) - r);
            z1 = Math.max(z1, Math.max(e.getZ(), e.zOld) + r);
            y0 = Math.min(y0, Math.min(e.getY(), e.yOld) - r - 1.1);
        }
        if (OcclusionCuller.occludedObject((float) (x0 - camX), (float) (y0 - camY), (float) (z0 - camZ),
                (float) (x1 - camX), (float) (y1 - camY), (float) (z1 - camZ))) {
            entitiesHidden++;
            return true;
        }
        return false;
    }

    /** 벽 너머로도 보여야 하는 것(이름표·발광·줄·광선 등)은 빼고, 모양이 상자 안에 머무는 것만 */
    private static boolean eligible(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (e == mc.getCameraEntity() || e instanceof Player || e.hasCustomName() || mc.shouldEntityAppearGlowing(e)) return false;
        if (e instanceof EnderDragon || e instanceof WitherBoss || e instanceof Guardian) return false;
        if (e instanceof Leashable l && l.getLeashHolder() != null) return false;
        if (mc.player != null && (e.hasPassenger(mc.player) || mc.player.getVehicle() == e)) return false;
        return e instanceof LivingEntity || e instanceof ItemEntity || e instanceof ExperienceOrb || e instanceof HangingEntity;
    }

    /** 블록 엔티티(상자·표지판·현수막 등): 블록 둘레로 넉넉하게 (2칸짜리 침대·큰 상자, 위아래로 늘어지는 현수막 포함) */
    public static boolean blockEntityHidden(BlockEntity be, double camX, double camY, double camZ) {
        if (!on()) return false;
        BlockPos p = be.getBlockPos();
        float x = (float) (p.getX() - camX), y = (float) (p.getY() - camY), z = (float) (p.getZ() - camZ);
        if (OcclusionCuller.occludedObject(x - 1.0f, y - 1.5f, z - 1.0f, x + 2.0f, y + 2.5f, z + 2.0f)) {
            blockEntitiesHidden++;
            return true;
        }
        return false;
    }
}
