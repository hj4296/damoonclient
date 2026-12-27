package net.damoon.bot.task;

import net.damoon.bot.Act;
import net.damoon.bot.Bot;
import net.damoon.bot.Inv;
import net.damoon.bot.Nav;
import net.damoon.bot.Scan;
import net.damoon.bot.path.Goal;
import net.damoon.bot.path.PathExec;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;

/** 빈 양동이에 물 담기 (엔드에서 떨어질 때 물 낙법용) */
public class WaterTask extends Task {
    /** 못 뜨는 물 (다시 시작해도 기억, 3분 뒤 잊음) */
    private static final Set<Long> bad = new HashSet<>();
    private static int badSince;

    public static boolean isBad(BlockPos b) { return bad.contains(b.asLong()); }

    private int tries, wait, ticks, pickTicks;
    private BlockPos pick;
    private String detail = "";

    @Override public String name() { return "물 담기"; }
    @Override public String detail() { return detail; }

    @Override
    public S tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (Inv.has(p, Items.WATER_BUCKET)) return S.DONE;
        if (!Inv.has(p, Items.BUCKET) || ++ticks > 20 * 60 * 3) return S.FAILED;
        if (wait > 0) { wait--; return S.RUNNING; }
        if (bot.ticks < badSince || bot.ticks - badSince > 20 * 180) { bad.clear(); badSince = bot.ticks; }
        detail = "물 뜨러 가는 중";
        // 한번 고른 물은 없어지거나 못 갈 때까지 그대로 (걸음마다 '가장 가까운 물'이 바뀌어 물가에서 왔다 갔다 하던 문제)
        BlockPos src = pick;
        if (src == null || bad.contains(src.asLong()) || !l.getFluidState(src).is(FluidTags.WATER) || !l.getFluidState(src).isSource() || ++pickTicks > 20 * 40) {
            if (src != null && pickTicks > 20 * 40) bad.add(src.asLong());
            pickTicks = 0;
            src = pick = Scan.nearest(l, PathExec.feet(p), 4, p.getBlockY() - 24, p.getBlockY() + 40,
                s -> s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource(),
                b -> l.getBlockState(b.above()).isAir() && !bad.contains(b.asLong()));
        }
        if (src == null) return S.FAILED;
        if (Act.reach(p, new net.minecraft.world.phys.AABB(src)) > 4.0) {
            Nav.R r = bot.nav.go(new Goal.Reach(src, 3.0));
            if (r == Nav.R.FAILED) { bot.nav.stop(); bad.add(src.asLong()); }
            return S.RUNNING;
        }
        bot.nav.stop();
        Vec3 aim = Vec3.atCenterOf(src).add(0, 0.4, 0);
        if (ObsidianTask.useBucket(bot, Items.BUCKET, aim)) { wait = 5; if (++tries > 12) { bad.add(src.asLong()); tries = 0; } }
        return S.RUNNING;
    }
}
