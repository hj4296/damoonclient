package net.damoon.bot;

import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 침대 폭격 (스피드런의 '원 사이클'): 드래곤이 가운데 기둥에 내려앉으면 머리 밑에 침대를 놓고 터뜨림.
 * 엔드에서 침대를 쓰면 위력 5로 폭발 → 머리에 한 번에 약 50. 나는 2칸 벽 뒤에 서서 안 다침.
 * 크리스탈은 가운데에서 40칸쯤 떨어져 있어 앉아 있는 동안엔 회복을 못 하므로 안 깨도 됨.
 */
public final class BedBomb {
    private Direction dir;      // 가운데 → 내 자리 방향
    private BlockPos stand;
    private int boom = -100, bombs, tries;
    public String info = "";

    /** 폭격할 때: 가운데로 내려오는 마지막 구간 ~ 앉음 ~ 날아오르는 처음 */
    public static boolean near(EnderDragon d) {
        var c = d.getPhaseManager().getCurrentPhase();
        double h = Math.hypot(d.getX(), d.getZ());
        return c.isSitting() || h < 16 && d.getY() < 78 && (c.getPhase() == EnderDragonPhase.LANDING || c.getPhase() == EnderDragonPhase.TAKEOFF);
    }

    public static int beds(LocalPlayer p) { return Inv.count(p, s -> s.is(ItemTags.BEDS)); }

    private static boolean solid(ClientLevel l, BlockPos b) { return !l.getBlockState(b).getCollisionShape(l, b).isEmpty(); }

    private static int top(ClientLevel l, int x, int z) {
        for (int y = 80; y > 40; y--) if (solid(l, new BlockPos(x, y, z))) return y;
        return 0;
    }

    /** 가운데에서 네 방향 중 평평한 자리: 9칸(나) 8칸(벽) 7·6칸(침대) */
    private void pick(ClientLevel l, LocalPlayer p) {
        double bs = 1e9;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            int y = top(l, d.getStepX() * 9, d.getStepZ() * 9) + 1;
            if (y < 45) continue;
            BlockPos s = new BlockPos(d.getStepX() * 9, y, d.getStepZ() * 9);
            double c = Math.sqrt(p.blockPosition().distSqr(s)) * 0.2 + tries * 0;
            for (int k = 5; k <= 9; k++) {
                int t = top(l, d.getStepX() * k, d.getStepZ() * k) + 1;
                c += Math.abs(t - y) * (t > y ? 6 : 2);
            }
            if (c < bs) { bs = c; dir = d; stand = s; }
        }
    }

    private int away;

    private static double headDist(EnderDragon d, BlockPos b) {
        return d.head.position().add(0, d.head.getBbHeight() * 0.5, 0).distanceTo(Vec3.atCenterOf(b));
    }

    /** 지금 머리가 있는 칸 밑에 침대가 오도록 자리를 다시 고름 */
    private boolean repick(ClientLevel l, EnderDragon d) {
        int hx = net.minecraft.util.Mth.floor(d.head.getX()), hz = net.minecraft.util.Mth.floor(d.head.getZ());
        Direction best = null;
        BlockPos bs = null;
        double bc = 1e9;
        for (Direction q : Direction.Plane.HORIZONTAL) {
            double dot = q.getStepX() * (d.head.getX() - d.getX()) + q.getStepZ() * (d.head.getZ() - d.getZ());
            if (dot < 2.5) continue; // 몸통·목 쪽에는 서지 않음
            int y = top(l, hx + q.getStepX() * 3, hz + q.getStepZ() * 3) + 1;
            double c = -dot * 0.3;
            for (int k = 0; k <= 3; k++) c += Math.max(0, top(l, hx + q.getStepX() * k, hz + q.getStepZ() * k) + 1 - y) * 5;
            if (y < 45 || y > stand.getY() + 4) continue;
            if (c < bc) { bc = c; best = q; bs = new BlockPos(hx + q.getStepX() * 3, y, hz + q.getStepZ() * 3); }
        }
        if (best == null || bs.equals(stand)) return false;
        dir = best;
        stand = bs;
        return true;
    }

    public boolean tick(Bot bot, EnderDragon d) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (stand == null) { pick(l, p); if (stand == null) return false; bot.log("침대 폭격 자리: " + stand.toShortString() + " (침대 " + beds(p) + "개)"); }
        var ph = d.getPhaseManager().getCurrentPhase().getPhase();
        boolean sit = d.getPhaseManager().getCurrentPhase().isSitting();
        boolean near = near(d);
        bot.reflex.bedReady = false;
        String hp = String.format("드래곤 %.0f/200, 침대 %d", d.getHealth(), beds(p));
        BlockPos f = PathExec.feet(p);
        // 폭발로 발밑이 꺼졌으면 그 높이에서 이어 감
        if (f.getX() == stand.getX() && f.getZ() == stand.getZ() && f.getY() < stand.getY() && f.getY() >= stand.getY() - 3 && p.onGround()) stand = f;
        // 기다리는 동안은 가운데에서 떨어져 있음 (가까울수록 화염구를 자주 쏨). 내려올 기미가 보이면 자리로
        if (!near && ph != EnderDragonPhase.LANDING && ph != EnderDragonPhase.LANDING_APPROACH) {
            int wx = dir.getStepX() * 40, wz = dir.getStepZ() * 40;
            double away = Math.hypot(p.getX() - wx, p.getZ() - wz);
            info = hp + " — 멀리서 내려앉기를 기다림";
            if (away > 6) { if (bot.nav.go(new Goal.NearXZ(wx, wz, 4)) == Nav.R.FAILED) bot.nav.stop(); }
            else { bot.nav.stop(); bot.ctl.lookAt(p, d.position()); }
            return true;
        }
        if (!f.equals(stand)) {
            info = hp + " — 폭격 자리로";
            if (f.distSqr(stand) <= 2 && Math.abs(f.getY() - stand.getY()) <= 1) {
                bot.nav.stop();
                bot.pathDriving = true;
                bot.ctl.lookYaw(p, Vec3.atBottomCenterOf(stand), 20f);
                bot.ctl.fwd = true;
                if (p.horizontalCollision && p.onGround()) bot.ctl.jump = true;
                return true;
            }
            if (bot.nav.go(new Goal.Block(stand.getX(), stand.getY(), stand.getZ(), false)) == Nav.R.FAILED) { bot.nav.stop(); stand = null; tries++; }
            return true;
        }
        bot.nav.stop();
        bot.reflex.bedReady = true;
        double ox = stand.getX() + 0.5 - p.getX(), oz = stand.getZ() + 0.5 - p.getZ();
        if (ox * ox + oz * oz > 0.03) bot.ctl.moveToward(p, Vec3.atBottomCenterOf(stand));
        Direction in = dir.getOpposite();
        // 앉았는데 머리가 1.5초 넘게 다른 쪽에 있으면 머리 옆으로 자리를 옮김
        away = sit && headDist(d, stand.relative(in, 3)) > 3.4 ? away + 1 : 0;
        if (away > 30 && ph != EnderDragonPhase.SITTING_FLAMING && repick(l, d)) { away = 0; bot.dbg("머리 옆으로 자리 옮김 " + stand.toShortString()); return true; }
        BlockPos w = stand.relative(in), foot = w.relative(in), headPos = foot.relative(in);
        if (near && bot.ticks % 5 == 0) bot.dbg(String.format("드래곤 %s 체력 %.0f 몸 %.1f %.1f %.1f 머리 %.1f %.1f %.1f 목 %.1f %.1f 나 %.1f %.1f %.1f hp %.0f", ph, d.getHealth(), d.getX(), d.getY(), d.getZ(),
                d.head.getX(), d.head.getY(), d.head.getZ(), d.getSubEntities()[1].getX(), d.getSubEntities()[1].getZ(), p.getX(), p.getY(), p.getZ(), p.getHealth()));
        // 침대 방향은 내가 보는 방향이므로 항상 가운데를 봄
        bot.ctl.speed = 90f;
        bot.ctl.look(in.toYRot(), near ? 20f : -10f);
        bot.reflex.building = true;
        double hd = headDist(d, headPos);
        boolean placed = l.getBlockState(foot).getBlock() instanceof BedBlock;
        double limit = sit ? 3.4 : ph == EnderDragonPhase.TAKEOFF ? 6.5 : 4.6;
        boolean go = near && hd < limit && (sit || bot.ticks - boom > 30 || ph == EnderDragonPhase.TAKEOFF);
        info = hp + String.format(" — 머리가 오기를 기다림 (%.1f칸)", hd);
        bot.reflex.building = go || placed;
        // 드래곤은 앉아서 '보이는' 플레이어 쪽으로 머리를 돌림 → 벽은 터뜨리기 직전에만 세움
        if (!go) {
            bot.ctl.look(in.toYRot(), -10f);
            if (sit && solid(l, w.above())) { Act.dig(bot, w.above()); info = hp + " — 드래곤이 나를 보게 벽 위를 헒"; }
            return true;
        }
        // 1) 벽 2칸 (폭발마다 부서지므로 다시 세움)
        if (!solid(l, w) || !solid(l, w.above())) {
            info = hp + " — 폭발 막을 벽 세우는 중";
            if (!solid(l, w)) {
                if (!solid(l, w.below())) { click(p, stand.below(), in); return true; }
                click(p, w.below(), Direction.UP);
            }
            click(p, w, Direction.UP);
            if (!placed) return true;
        }
        if (placed) {
            // 머리가 가까울 때, 그리고 지난 폭발의 무적(0.5초)이 끝났을 때 터뜨림
            if (hd < limit && bot.ticks - boom >= 10) {
                p.setShiftKeyDown(false);
                Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(foot), Direction.UP, foot, false));
                boom = bot.ticks;
                bot.log(String.format("침대 폭발 %d (드래곤 %.0f, 머리까지 %.1f칸, 내 체력 %.0f, %s)", ++bombs, d.getHealth(), hd, p.getHealth(), ph));
            }
            return true;
        }
        for (BlockPos b : new BlockPos[]{foot, headPos})
            if (!l.getBlockState(b).canBeReplaced()) { info = hp + " — 침대 놓을 자리 치우는 중"; Act.dig(bot, b); return true; }
        {
            if (!Inv.select(p, x -> x.is(ItemTags.BEDS))) return false;
            if (Math.abs(net.minecraft.util.Mth.wrapDegrees(p.getYRot() - in.toYRot())) > 30 || !p.getMainHandItem().is(ItemTags.BEDS)) return true;
            Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(w).add(Vec3.atLowerCornerOf(in.getNormal()).scale(0.5)), in, w, false));
            p.swing(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private static void click(LocalPlayer p, BlockPos against, Direction face) {
        if (!Inv.select(p, Inv.is(net.minecraft.world.item.Items.OBSIDIAN)) && !Inv.select(p, Inv.throwaway())) return;
        Vec3 hit = Vec3.atCenterOf(against).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
        Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(hit, face, against, false));
        p.swing(InteractionHand.MAIN_HAND);
    }
}
