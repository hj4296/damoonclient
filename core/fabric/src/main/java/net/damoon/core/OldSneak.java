package net.damoon.core;

import net.damoon.core.common.Cfg;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 1.7 웅크리기 (1.21): 1.14 부터는 웅크리면 눈높이가 1.62 → 1.27 로 크게 내려감.
 * 켜면 1.7 처럼 0.08 만 내려가고(1.62 → 1.54), 1.7.10 원래 코드의 움직임대로
 * 내려갈 때는 한 틱에, 일어설 때는 틱마다 남은 거리의 0.4 만 남기며 올라옴.
 * 1.21 은 웅크린 몸이 실제로 낮아서, 화면만 올리면 십자선과 실제로 맞는 곳이 어긋남 →
 * 조준(바라보는 블록·엔티티 고르기)도 같은 높이에서 계산함.
 * 머리 위가 막혀서 일어설 수 없는 곳에서는 화면이 블록 속으로 들어가지 않게 원래 높이를 씀.
 */
public final class OldSneak {
    /** 웅크렸을 때 내려가는 높이 (1.7 / 1.8, 키 1.62 기준) */
    private static final float DROP = 0.08F;

    /** 카메라가 이번 틱에 1.7 웅크리기 높이를 쓰는지 (카메라 틱에서 정함) */
    private static boolean active;
    /** 카메라 눈높이 (이전 틱, 이번 틱): 조준 계산에 씀 */
    private static float eyeOld, eye;

    private OldSneak() {}

    /** 카메라 틱 시작: 이 엔티티의 화면에 1.7 웅크리기를 쓸지 */
    public static boolean begin(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        active = e != null && e == mc.player && Cfg.onAnd("oldanim", "sneakheight");
        return active;
    }

    /** 카메라가 따라갈 눈높이 */
    public static float target(Entity e) {
        if (!(e instanceof Player)) return e.getEyeHeight();
        Player p = (Player) e;
        Pose pose = p.getPose();
        if (pose != Pose.CROUCHING || !canStand(p)) return e.getEyeHeight();
        float stand = p.getEyeHeight(Pose.STANDING);
        return stand - DROP * stand / 1.62F;
    }

    /** 카메라가 목표 높이를 따라가는 빠르기 (원래 0.5). 서기·웅크리기 사이에서만 1.7 처럼 */
    public static float speed(Entity e, float current, float target, float original) {
        if (!(e instanceof Player)) return original;
        Player p = (Player) e;
        Pose pose = p.getPose();
        if (pose != Pose.STANDING && pose != Pose.CROUCHING) return original;
        float stand = p.getEyeHeight(Pose.STANDING);
        // 원래(1.27)까지 내려가는 경우(머리 위가 막힘)는 원래처럼 천천히
        if (target < stand - DROP * stand / 1.62F - 0.001F) return original;
        return target < current ? 1.0F : 0.6F;
    }

    /** 카메라 틱 끝: 조준에 쓸 눈높이를 받아 둠 */
    public static void cameraEye(float old, float now) {
        eyeOld = old;
        eye = now;
    }

    private static boolean aiming(Entity e) {
        return active && e == Minecraft.getInstance().player && Cfg.onAnd("oldanim", "sneakheight");
    }

    /** 조준 시작점: 화면과 같은 눈높이 */
    public static Vec3 eyePosition(Entity e, float partialTick) {
        if (!aiming(e)) return e.getEyePosition(partialTick);
        double x = e.xo + (GameImpl.ex(e) - e.xo) * partialTick;
        double y = e.yo + (GameImpl.ey(e) - e.yo) * partialTick;
        double z = e.zo + (GameImpl.ez(e) - e.zo) * partialTick;
        return new Vec3(x, y + eyeOld + (eye - eyeOld) * partialTick, z);
    }

    /** 바라보는 블록 (Entity.pick 과 같고 시작점만 화면 눈높이) */
    public static HitResult pick(Entity e, double range, float partialTick, boolean fluids) {
        if (!aiming(e)) return e.pick(range, partialTick, fluids);
        Vec3 from = eyePosition(e, partialTick);
        Vec3 view = e.getViewVector(partialTick);
        Vec3 to = from.add(view.x * range, view.y * range, view.z * range);
        return e.level().clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                fluids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, e));
    }

    /** 일어설 자리가 있는지 (머리 위가 막혀 있으면 원래 높이) */
    private static boolean canStand(Player p) {
//#if MC >= 1.16
        AABB box = p.getDimensions(Pose.STANDING).makeBoundingBox(p.position()).deflate(1.0E-7);
//#else
        net.minecraft.world.entity.EntityDimensions d = p.getDimensions(Pose.STANDING);
        double hw = d.width / 2.0;
        double px = GameImpl.ex(p), py = GameImpl.ey(p), pz = GameImpl.ez(p);
        AABB box = new AABB(px - hw, py, pz - hw, px + hw, py + d.height, pz + hw).deflate(1.0E-7);
//#endif
        return p.level().noCollision(p, box);
    }
}
