package net.damoon.bot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.phys.Vec3;

/** 물 건너기: 보트를 띄워 타고 목표 쪽으로 달림 (초당 약 8칸, 헤엄은 약 2칸). 뭍에 닿으면 내려서 보트를 도로 챙김 */
public final class BoatRide {
    private int cooldown, placeTicks, mountTicks, slow, collect, boatId = -1;
    private Vec3 last;
    private boolean riding;

    /** 물 위를 (x0,z0)에서 yaw 방향으로 몇 칸이나 갈 수 있는지 */
    private static int run(ClientLevel l, double x0, double z0, double dx, double dz, int y, int max) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int t = 1; t <= max; t++) for (int side = -1; side <= 1; side++) {
            int x = Mth.floor(x0 + dx * t - dz * side * 0.8), z = Mth.floor(z0 + dz * t + dx * side * 0.8);
            if (!l.hasChunk(x >> 4, z >> 4)) return t - 1;
            if (!BlockUtil.isWater(l.getBlockState(m.set(x, y, z)))) return t - 1;
            if (!l.getBlockState(m.set(x, y + 1, z)).getCollisionShape(l, m).isEmpty()) return t - 1;
        }
        return max;
    }

    /** 목표 쪽으로 가장 멀리 트인 물길의 방향 (라디안), 없으면 NaN */
    private static double heading(ClientLevel l, Vec3 at, double gx, double gz, int y, int need) {
        double base = Math.atan2(gz - at.z, gx - at.x), best = Double.NaN, bs = 0;
        for (int k = 0; k <= 16; k++) {
            double a = base + (k % 2 == 0 ? 1 : -1) * ((k + 1) / 2) * Math.toRadians(10);
            int r = run(l, at.x, at.z, Math.cos(a), Math.sin(a), y, 40);
            double s = r * Math.cos(a - base);
            if (r >= need && s > bs + 1) { bs = s; best = a; }
        }
        return best;
    }

    /** 보트를 다루는 중이면 true */
    public boolean tick(Bot bot, double gx, double gz) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (cooldown > 0) cooldown--;
        if (p.getVehicle() instanceof Boat b) {
            if (!riding) { riding = true; slow = 0; last = b.position(); boatId = b.getId(); bot.nav.dropPath(); bot.log("보트로 물을 건넘"); }
            int y = Mth.floor(b.getY() + 0.1);
            if (!BlockUtil.isWater(l.getBlockState(BlockPos.containing(b.getX(), y, b.getZ())))) y--;
            double dist = Math.hypot(gx - b.getX(), gz - b.getZ());
            double h = heading(l, b.position(), gx, gz, y, 2);
            if (bot.ticks % 20 == 0) {
                slow = b.position().distanceTo(last) < 1.5 ? slow + 1 : 0;
                last = b.position();
            }
            if (dist < 6 || slow >= 2 || Double.isNaN(h) && slow >= 1) {
                bot.ctl.sneak = true; // 내리기
                collect = 60;
                return true;
            }
            if (Double.isNaN(h)) h = Math.atan2(gz - b.getZ(), gx - b.getX());
            float want = (float) Math.toDegrees(h) - 90f;
            float diff = Mth.wrapDegrees(want - b.getYRot());
            // 보트는 돌던 탄력이 남으므로 미리 뗌
            if (diff > 6) bot.ctl.right = true; else if (diff < -6) bot.ctl.left = true;
            bot.ctl.fwd = Math.abs(diff) < 60;
            bot.ctl.look(want, 10f);
            return true;
        }
        if (riding) { riding = false; cooldown = 20 * 6; }
        if (collect > 0) {
            collect--;
            Entity e = l.getEntity(boatId);
            if (e != null && e.isAlive() && e.distanceTo(p) < 4.5) {
                Inv.selectWeapon(p);
                bot.ctl.lookAt(p, e.position().add(0, 0.3, 0));
                if (bot.ctl.aimed(p, 25)) Act.attack(bot, e, 0.5f);
                return true;
            }
            for (Entity o : l.entitiesForRendering())
                if (o instanceof ItemEntity ie && ie.getItem().is(ItemTags.BOATS) && ie.distanceTo(p) < 5) {
                    bot.ctl.lookYaw(p, ie.position(), 20f);
                    bot.ctl.fwd = true;
                    if (p.isInWater()) bot.ctl.jump = true;
                    return true;
                }
            if (EnderTrap.hasBoat(p)) collect = 0;
            return collect > 40;
        }
        if (cooldown > 0 || !EnderTrap.hasBoat(p) && mountTicks == 0) return false;
        if (Math.hypot(gx - p.getX(), gz - p.getZ()) < 30) return false;
        // 띄운 보트에 타기
        if (mountTicks > 0) {
            mountTicks--;
            if (mountTicks == 1) { bot.dbg("보트에 못 탐"); cooldown = 20 * 15; }
            for (Entity e : l.entitiesForRendering())
                if (e instanceof Boat b && b.getPassengers().isEmpty() && b.distanceTo(p) < 5) {
                    bot.ctl.lookAt(p, b.position().add(0, 0.3, 0));
                    if (bot.ticks % 3 == 0) Minecraft.getInstance().gameMode.interact(p, b, InteractionHand.MAIN_HAND);
                    boatId = b.getId();
                    if (mountTicks == 0) { collect = 60; cooldown = 20 * 10; }
                    return true;
                }
            return mountTicks > 0;
        }
        if (placeTicks == 0 && bot.ticks % 5 != 0) return false;
        // 물 높이: 헤엄치는 중이면 수면, 물가면 발밑 물
        BlockPos w = null;
        double ang = Math.atan2(gz - p.getZ(), gx - p.getX());
        for (int t = p.isInWater() ? 0 : 1; t <= 3 && w == null; t++) {
            int x = Mth.floor(p.getX() + Math.cos(ang) * t), z = Mth.floor(p.getZ() + Math.sin(ang) * t);
            for (int y = Mth.floor(p.getY()) + 2; y >= Mth.floor(p.getY()) - 2; y--) {
                BlockPos q = new BlockPos(x, y, z);
                if (BlockUtil.isWater(l.getBlockState(q)) && l.getBlockState(q.above()).isAir()) { w = q; break; }
            }
        }
        if (w == null || Math.abs(w.getY() + 1 - p.getY()) > 2.5) { placeTicks = 0; return false; }
        double h = heading(l, Vec3.atCenterOf(w), gx, gz, w.getY(), 16);
        if (Double.isNaN(h)) { placeTicks = 0; return false; }
        if (++placeTicks > 60) { bot.dbg(String.format("보트 못 띄움: 눈 %.2f 수면 %d 조준 %.0f", p.getEyeY(), w.getY() + 1, p.getXRot())); placeTicks = 0; cooldown = 20 * 15; return false; }
        if (p.isInWater()) bot.ctl.jump = true;
        if (!Inv.select(p, s -> s.getItem() instanceof BoatItem)) return false;
        bot.nav.dropPath();
        Vec3 aim = new Vec3(p.getX() + Math.cos(h) * 2.2, w.getY() + 0.9, p.getZ() + Math.sin(h) * 2.2);
        bot.ctl.speed = 60f;
        bot.ctl.lookAt(p, aim);
        if (p.getEyeY() > w.getY() + 0.92 && bot.ctl.aimed(p, 8) && p.getMainHandItem().getItem() instanceof BoatItem) {
            Minecraft.getInstance().gameMode.useItem(p, InteractionHand.MAIN_HAND);
            p.swing(InteractionHand.MAIN_HAND);
            mountTicks = 40;
            placeTicks = 0;
        }
        return true;
    }
}
