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

    private int still;
    private BlockPos ring;
    private Vec3 lastFly;
    private final Archer archer = new Archer();
    private Vec3 lastHead;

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
        // 확실히 나아질 때만 옮김 (비스듬한 머리 옆에서 두 자리를 왔다 갔다 하던 문제)
        double now = headDist(d, stand.relative(dir.getOpposite(), 3)), then = headDist(d, bs.relative(best.getOpposite(), 3));
        double gap = (stand.getX() + 0.5 - d.head.getX()) * dir.getStepX() + (stand.getZ() + 0.5 - d.head.getZ()) * dir.getStepZ();
        if (now <= 3.3 && gap >= 1.8 && now - then < 0.8) return false;
        if (now > 3.3 && now - then < 0.3) return false;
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
            else {
                bot.nav.stop();
                // 기다리는 동안 남은 화살로 날아다니는 드래곤을 쏨 (남은 철창 크리스탈의 회복을 상쇄)
                Vec3 h = d.head.getBoundingBox().getCenter(), v = lastFly == null ? Vec3.ZERO : d.position().subtract(lastFly);
                double dist = p.getEyePosition().distanceTo(h);
                if (Inv.has(p, net.minecraft.world.item.Items.BOW) && Inv.count(p, net.minecraft.world.item.Items.ARROW) > 0 && dist > 6 && dist < 55 && p.hasLineOfSight(d) && d.getHealth() < 199) {
                    info = hp + " — 날아다니는 드래곤 저격";
                    archer.high = false;
                    archer.tick(bot, h, v);
                } else { archer.reset(); bot.ctl.lookAt(p, d.position()); }
            }
            lastFly = d.position();
            return true;
        }
        // 앉으면 머리를 거의 못 돌림 (방향은 착지할 때 정해짐) → 머리가 멈추는 즉시 그 옆으로 자리를 옮김
        if (sit) {
            Vec3 h = d.head.position();
            still = lastHead != null && h.distanceTo(lastHead) < 0.12 ? still + 1 : 0;
            lastHead = h;
            // 머리 둘레 1칸에 닿으면 한 번에 10씩 다침 → 머리와 내 자리 사이가 2.2칸보다 좁아도 옮김
            double gap = (stand.getX() + 0.5 - h.x) * dir.getStepX() + (stand.getZ() + 0.5 - h.z) * dir.getStepZ();
            if (still >= 3 && (headDist(d, stand.relative(dir.getOpposite(), 3)) > 2.8 || gap < 2.2) && bot.ticks - boom >= 5 && repick(l, d)) {
                still = 0;
                bot.dbg("머리 옆으로 자리 옮김 " + stand.toShortString() + " 내 위치 " + f.toShortString());
            }
        } else { still = 0; lastHead = null; }
        archer.reset();
        if (!f.equals(stand)) {
            info = hp + " — 폭격 자리로";
            if (f.distSqr(stand) <= 2 && Math.abs(f.getY() - stand.getY()) <= 1) {
                bot.nav.stop();
                bot.pathDriving = true;
                bot.ctl.lookYaw(p, Vec3.atBottomCenterOf(stand), 20f);
                bot.ctl.fwd = true;
                bot.ctl.speed = 90f;
                if (p.horizontalCollision && p.onGround()) bot.ctl.jump = true;
                return true;
            }
            // 드래곤 날개(몸에서 10칸)에 스치면 공중으로 날아감 → 가운데에서 13칸 떨어져 빙 돌아서 감
            double a0 = Math.atan2(p.getZ() - d.getZ(), p.getX() - d.getX()), a1 = Math.atan2(stand.getZ() + 0.5 - d.getZ(), stand.getX() + 0.5 - d.getX());
            double da = net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(a1 - a0));
            if (near && Math.abs(da) > 35) {
                double an = a0 + Math.toRadians(Math.copySign(Math.min(45, Math.abs(da)), da));
                int wx = (int) Math.floor(d.getX() + Math.cos(an) * 13), wz = (int) Math.floor(d.getZ() + Math.sin(an) * 13);
                info = hp + String.format(" — 날개를 피해 돌아서 머리 쪽으로 (%.0f°)", Math.abs(da));
                if (ring == null || Math.hypot(ring.getX() - p.getX(), ring.getZ() - p.getZ()) < 5 || ring.distSqr(new BlockPos(wx, ring.getY(), wz)) > 200) ring = new BlockPos(wx, top(l, wx, wz) + 1, wz);
                if (bot.nav.go(new Goal.Near(ring, 2)) == Nav.R.FAILED) bot.nav.stop();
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
        BlockPos w = stand.relative(in), foot = w.relative(in), headPos = foot.relative(in);
        if (near && bot.ticks % 5 == 0) bot.dbg(String.format("드래곤 %s 체력 %.0f 몸 %.1f %.1f %.1f 머리 %.1f %.1f %.1f 목 %.1f %.1f 나 %.1f %.1f %.1f hp %.0f", ph, d.getHealth(), d.getX(), d.getY(), d.getZ(),
                d.head.getX(), d.head.getY(), d.head.getZ(), d.getSubEntities()[1].getX(), d.getSubEntities()[1].getZ(), p.getX(), p.getY(), p.getZ(), p.getHealth()));
        // 침대 방향은 내가 보는 방향이므로 항상 가운데를 봄
        bot.ctl.speed = 90f;
        bot.ctl.look(in.toYRot(), near ? 20f : -10f);
        bot.reflex.building = true;
        double hd = headDist(d, headPos);
        boolean placed = l.getBlockState(foot).getBlock() instanceof BedBlock;
        double limit = sit ? 3.4 : ph == EnderDragonPhase.TAKEOFF ? 6.5 : 4.0;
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
