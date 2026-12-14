package net.damoon.iridium.tick;

import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.cull.Drawn;
import net.damoon.iridium.cull.Occlusion;
import net.damoon.iridium.mixin.LivingEntityHeadAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * 안 보이는 엔티티 틱 줄이기: 최근 프레임에 그리지 않은(화면 밖·벽 뒤·먼) 가만히 있는 몹은 틱에서 물·불 검사, 몸 돌리기, 효과 입자처럼
 * 보일 때만 의미 있는 계산을 건너뜀. 머리를 돌리는 중·걷는 동작이 남은 중·팔을 휘두르는 중·플레이어 가까이(밀기)면 그 부분(aiStep)은 그대로 돎.
 * 바닥에 가만히 있는 아이템은 틱 수만 셈. 보이게 되면 그 프레임 다음 틱부터 원래대로 돌고, 1초에 한 번은 원래 틱을 돌려 상태가 오래 묵지 않게 함.
 * 클라이언트 화면용 상태만 다루고, 몹의 실제 움직임·행동은 서버가 정하므로 게임 결과는 같음.
 * EntityCulling 모드(같은 기능)나 다문 코어가 있으면 그쪽에 맡김.
 */
public final class TickCull {
    private TickCull() {}

    /** 엔티티를 고르는 패스(프레임마다 한 번)를 센 수 */
    public static int frame;
    /** 지금까지 가볍게 돈 틱 수 (측정·화면 표시용) */
    public static long skipped;

    private static final byte TYPE_UNKNOWN = 0, TYPE_NEVER = 1, TYPE_OK = 2, TYPE_OK_KEEP_AI = 3;

    /** 틱이 화면 밖에서도 소리를 내거나(팬텀 날갯짓, 워든 심장 소리, 브리즈·스니퍼·구리 골렘) 보스라서 늘 원래대로 돌리는 종류 */
    private static final Set<EntityType<?>> ALWAYS = Set.of(EntityType.PLAYER, EntityType.ENDER_DRAGON, EntityType.WITHER, EntityType.WARDEN,
            EntityType.PHANTOM, EntityType.BREEZE, EntityType.SNIFFER, EntityType.COPPER_GOLEM, EntityType.SHULKER);
    /** aiStep에서 소리를 내는 종류 (블레이즈 타는 소리, 가디언 퍼덕임, 환술사 분신 소리): aiStep은 늘 돌림 */
    private static final Set<EntityType<?>> KEEP_AI = Set.of(EntityType.BLAZE, EntityType.GUARDIAN, EntityType.ELDER_GUARDIAN, EntityType.ILLUSIONER);
    /** 이 거리 안이면 플레이어를 밀 수 있으므로 aiStep을 돌림 */
    private static final double PUSH_RANGE_SQR = 8 * 8;

    public static boolean active() {
        // 그릴 엔티티를 고르는 패스가 한 번도 안 돌았으면(다른 모드가 그 부분을 바꿨으면) 아무것도 건너뛰지 않음
        return frame > 0 && !Occlusion.YIELD && IridiumConfig.INSTANCE.entityTickCullingActive();
    }

    /** 렌더 스레드: 이번 프레임에 그리기로 한 엔티티 표시 */
    public static void markDrawn(Entity e) {
        ((Drawn) e).iridium$setDrawnFrame(frame);
    }

    /** 클라이언트 틱(렌더 스레드)에서: 이 엔티티 틱을 가볍게 돌았으면 true */
    public static boolean tryLightTick(Minecraft mc, Entity e) {
        Drawn d = (Drawn) e;
        // 최근 2프레임 안에 그렸으면 원래대로
        if (frame - d.iridium$drawnFrame() <= 2) return false;
        // 처음 1초와, 그 뒤로도 1초에 한 번은 원래 틱 (엔티티마다 다른 틱에 돌아 한꺼번에 몰리지 않음)
        if (e.tickCount < 20 || (e.tickCount + e.getId()) % 20 == 0) return false;
        byte type = d.iridium$tickType();
        if (type == TYPE_UNKNOWN) d.iridium$setTickType(type = classify(e));
        if (type == TYPE_NEVER || !stillEnough(e) || e.isVehicle() || e == mc.getCameraEntity()) return false;

        e.setOldPosAndRot();
        e.tickCount++;
        if (e instanceof LivingEntity le) {
            // 원래 틱 첫머리처럼 이전 프레임용 머리·몸 방향을 맞춰 둠 (보이게 된 첫 프레임에 방향이 튀지 않게)
            le.yHeadRotO = le.yHeadRot;
            le.yBodyRotO = le.yBodyRot;
            if (type == TYPE_OK_KEEP_AI || needsAiStep(mc, le)) le.aiStep();
        }
        skipped++;
        return true;
    }

    /** 가볍게 돌아도 되는 상태인지 */
    private static boolean stillEnough(Entity e) {
        if (e instanceof LivingEntity le) {
            // 맞는 중(빨갛게 깜빡임)·죽는 중(쓰러지는 동작)은 보이자마자 맞아야 하므로 원래대로
            if (le.hurtTime > 0 || le.deathTime > 0 || le.isDeadOrDying()) return false;
            // 활 당기기·마시기처럼 아이템을 쓰는 중이면 진행 정도가 맞아야 하므로 원래대로
            if (le.isUsingItem()) return false;
            // 부풀고 있는 크리퍼는 돌아봤을 때 얼마나 부풀었는지가 정확해야 함
            if (le instanceof Creeper c && (c.getSwellDir() > 0 || c.isIgnited() || c.getSwelling(1.0F) > 0.0F)) return false;
            // 움직이는 중(서버가 보낸 새 위치로 옮겨 가는 중)이면 몸 방향이 따라가야 하므로 원래대로
            return !le.isInterpolating();
        }
        // 가만히 있는 아이템만: 바닥에 놓였거나 중력 없이 떠 있는 것 (떨어지거나 미끄러지는 중이면 원래대로)
        ItemEntity item = (ItemEntity) e;
        Vec3 v = item.getDeltaMovement();
        if (item.onGround()) return v.horizontalDistanceSqr() <= 1.0E-5 && Math.abs(v.y) <= 0.1;
        return item.isNoGravity() && v.lengthSqr() <= 1.0E-5;
    }

    /**
     * 가만히 있는 몹의 aiStep이 클라이언트에서 바꾸는 것: 머리 돌리기(서버가 보낸 방향), 걷는 동작이 멎어 가는 것, 팔 휘두르기, 가까운 플레이어 밀기.
     * 이 중 하나라도 할 일이 있으면 돌리고, 없으면 돌려도 바뀌는 것이 없으므로 건너뜀.
     */
    private static boolean needsAiStep(Minecraft mc, LivingEntity le) {
        if (((LivingEntityHeadAccessor) le).iridium$lerpHeadSteps() > 0 || le.walkAnimation.isMoving() || le.swinging) return true;
        Player p = mc.player;
        return p != null && le.distanceToSqr(p) < PUSH_RANGE_SQR;
    }

    private static byte classify(Entity e) {
        // 몹(플레이어 제외)과 아이템만. 다른 모드의 엔티티는 틱에서 무엇을 하는지 모르므로 건드리지 않음
        if (!(e instanceof LivingEntity || e instanceof ItemEntity) || e instanceof Player) return TYPE_NEVER;
        EntityType<?> type = e.getType();
        if (ALWAYS.contains(type) || !"minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace())) return TYPE_NEVER;
        return KEEP_AI.contains(type) ? TYPE_OK_KEEP_AI : TYPE_OK;
    }
}
