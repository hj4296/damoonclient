package net.damoon.iridium;

import net.damoon.iridium.cull.Occlusion;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/** 엔티티를 거리로 숨겨도 되는지 판단 */
public final class Culling {
    private Culling() {}

    /**
     * @return true면 이 프레임에서 그리지 않음
     */
    public static boolean shouldCullEntity(Entity entity, double camX, double camY, double camZ) {
        if (Occlusion.hidden(entity)) return true; // 벽·땅 뒤에 가려짐 (계산 스레드가 표시)
        IridiumConfig cfg = IridiumConfig.INSTANCE;
        if (!cfg.entityCullingActive()) return false;

        double dx = entity.getX() - camX;
        double dy = entity.getY() - camY;
        double dz = entity.getZ() - camZ;
        double max = cfg.entityDistance;
        if (dx * dx + dy * dy + dz * dz <= max * max) return false;
        if (isAlwaysVisible(entity)) return false;

        Stats.entities++;
        return true;
    }

    /** 멀리 있어도 반드시 보여야 하는 엔티티 */
    private static boolean isAlwaysVisible(Entity entity) {
        if (entity instanceof Player) return IridiumConfig.INSTANCE.alwaysRenderPlayers;
        // 날아오는 화살·삼지창·엔더 진주·폭죽·화염구: 멀리서 오는 걸 봐야 피할 수 있음
        if (entity instanceof Projectile) return true;
        // 보스는 크기가 커서 멀리서도 보여야 자연스러움
        if (entity instanceof EnderDragon || entity instanceof WitherBoss) return true;
        // 서버가 홀로그램 등에 쓰는 디스플레이 엔티티는 서버가 정한 보이는 거리를 따름
        if (entity instanceof Display) return true;
        if (entity instanceof LightningBolt) return true;
        // 발광 효과(분광 화살 등)는 일부러 멀리서 보이게 한 것
        if (entity.isCurrentlyGlowing()) return true;
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.getCameraEntity()) return true;
        return mc.player != null && (entity.hasPassenger(mc.player) || mc.player.getVehicle() == entity);
    }
}
