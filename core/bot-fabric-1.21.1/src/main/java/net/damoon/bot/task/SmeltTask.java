package net.damoon.bot.task;

import net.damoon.bot.Bot;
import net.damoon.bot.Clicks;
import net.damoon.bot.Inv;
import net.damoon.bot.Nav;
import net.damoon.bot.Placer;
import net.damoon.bot.Act;
import net.damoon.bot.path.Goal;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import java.util.function.Predicate;

/** 화로에 재료와 연료를 넣고 다 구워질 때까지 기다렸다가 꺼냄 */
public class SmeltTask extends Task {
    private final Predicate<ItemStack> input;
    private final Item output;
    private final int count;
    private BlockPos furnace;
    private int wait, tries, idle;
    private CraftTask sub;
    private String detail = "";
    private BlockPos placed;
    private boolean done;
    private int pickTicks;

    public SmeltTask(Predicate<ItemStack> input, Item output, int count) {
        this.input = input;
        this.output = output;
        this.count = count;
    }

    // 화로 여러 개로 동시에 굽기 (22개를 화로 하나로 구우면 220초, 4개면 60초)
    private final java.util.List<BlockPos> multi = new java.util.ArrayList<>();
    private int multiN = -1, loaded, share, collectAt, collectIdx, mTicks;
    private boolean pickPhase;
    private Item side;

    private S multiTick(Bot bot, LocalPlayer p, ClientLevel l) {
        if (++mTicks > 20 * 60 * 4) { bot.log("화로 여러 개로 굽기 시간 초과"); multiN = 1; if (p.containerMenu != p.inventoryMenu) p.closeContainer(); return S.RUNNING; }
        if (Inv.count(p, Items.FURNACE) + multi.size() < multiN && loaded == 0) {
            sub = new CraftTask(Items.FURNACE, multiN - multi.size());
            return S.RUNNING;
        }
        if (multi.size() < multiN) {
            detail = "화로 여러 개 놓는 중 (" + multi.size() + "/" + multiN + ")";
            BlockPos b = Placer.placeNear(bot, Items.FURNACE);
            if (b != null) { multi.add(b); wait = 2; tries = 0; }
            else if (++tries > 4 && dug < 14 && makeRoom(bot, p, l)) { }
            else if (tries > 60 + dug * 20) { tries = 0; if (multi.isEmpty()) multiN = 1; else multiN = multi.size(); }
            return S.RUNNING;
        }
        if (loaded < multiN) {
            detail = "화로 " + (loaded + 1) + "/" + multiN + "에 재료 넣는 중";
            if (!(p.containerMenu instanceof AbstractFurnaceMenu fm)) { Placer.open(bot, multi.get(loaded)); wait = 3; return S.RUNNING; }
            if (loaded == 0) share = (int) Math.ceil(Math.min(count - Inv.count(p, output), Inv.count(p, input)) / (double) Math.max(1, side != null ? multiN - 1 : multiN));
            boolean meat = side != null && loaded == multiN - 1;
            put(p, meat ? s -> s.is(side) : input, 0, share);
            int in = fm.getSlot(0).getItem().getCount();
            if (Inv.count(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL)) > 0) put(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), 1, (int) Math.ceil(in / 8.0));
            else put(p, fuel(), 1, (int) Math.ceil(in / 1.5));
            p.closeContainer();
            loaded++;
            wait = 3;
            collectAt = bot.ticks + share * 200 - (multiN - 1) * 8 + 10;
            return S.RUNNING;
        }
        if (bot.ticks < collectAt) { detail = "화로 " + multiN + "개로 동시에 굽는 중 (" + (collectAt - bot.ticks) / 20 + "초)"; return S.RUNNING; }
        if (collectIdx >= multiN) {
            // 남은 게 있으면 보통 방법으로 마저
            multiN = 1; done = Inv.count(p, output) >= count || Inv.count(p, input) == 0; return S.RUNNING;
        }
        BlockPos fb = multi.get(collectIdx);
        if (!pickPhase) {
            detail = "구운 것 꺼내는 중 (" + (collectIdx + 1) + "/" + multiN + ")";
            if (!l.getBlockState(fb).is(Blocks.FURNACE)) { collectIdx++; return S.RUNNING; }
            if (Act.reach(p, new net.minecraft.world.phys.AABB(fb)) > 4.2) { if (bot.nav.go(new Goal.Reach(fb, 3.2)) == Nav.R.FAILED) { bot.nav.stop(); collectIdx++; } return S.RUNNING; }
            if (!(p.containerMenu instanceof AbstractFurnaceMenu fm)) { bot.nav.stop(); Placer.open(bot, fb); wait = 3; return S.RUNNING; }
            if (!fm.getSlot(0).getItem().isEmpty() && fm.isLit()) return S.RUNNING;
            for (int sl = 0; sl <= 2; sl++) if (!fm.getSlot(sl).getItem().isEmpty()) Clicks.click(p, sl, 0, ClickType.QUICK_MOVE);
            p.closeContainer();
            // 화로는 하나만 다시 챙기고 나머지는 버려 둠 (조약돌 8개라 캐는 시간이 더 아까움)
            if (collectIdx == 0) { pickPhase = true; pickTicks = 0; } else collectIdx++;
            wait = 2;
            return S.RUNNING;
        }
        if (++pickTicks > 80 || Placer.pickUp(bot, fb, Blocks.FURNACE, Items.FURNACE)) { pickPhase = false; collectIdx++; }
        return S.RUNNING;
    }

    private int dug;
    private BlockPos digging;

    /** 좁은 굴이라 화로 놓을 칸이 없으면 옆 벽을 파서 자리를 냄. 팔 것이 없으면 false */
    private boolean makeRoom(Bot bot, LocalPlayer p, ClientLevel l) {
        if (digging != null && l.getBlockState(digging).isAir()) { digging = null; dug++; Act.stopDig(bot); tries = 0; return true; }
        if (digging == null) {
            BlockPos f = net.damoon.bot.path.PathExec.feet(p);
            double bs = 1e9;
            for (BlockPos q0 : BlockPos.betweenClosed(f.offset(-2, 0, -2), f.offset(2, 1, 2))) {
                BlockPos q = q0.immutable();
                if (q.getX() == f.getX() && q.getZ() == f.getZ()) continue;
                var st = l.getBlockState(q);
                float hard = st.getDestroySpeed(l, q);
                if (st.isAir() || !st.getFluidState().isEmpty() || hard < 0 || hard > 5 || l.getBlockEntity(q) != null) continue;
                boolean open = false, bad = false;
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                    var n = l.getBlockState(q.relative(d));
                    if (n.isAir()) open = true;
                    if (!n.getFluidState().isEmpty() || d == net.minecraft.core.Direction.UP && net.damoon.bot.BlockUtil.falls(n)) bad = true;
                }
                if (!open || bad) continue;
                double d = p.getEyePosition().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(q)) + hard * 0.5;
                if (d < bs) { bs = d; digging = q; }
            }
            if (digging == null) { dug = 99; return false; }
        }
        detail = "화로 놓을 자리 파는 중";
        Act.dig(bot, digging);
        return true;
    }

    private static void put(LocalPlayer p, Predicate<ItemStack> f, int slot, int n) {
        while (n > 0) {
            int src = Clicks.findInvSlot(p, f);
            if (src < 0) return;
            Clicks.click(p, src, 0, ClickType.PICKUP);
            int k = Math.min(n, p.containerMenu.getCarried().getCount());
            if (k <= 0) return;
            for (int i = 0; i < k; i++) Clicks.click(p, slot, 1, ClickType.PICKUP);
            n -= k;
            Clicks.click(p, src, 0, ClickType.PICKUP);
            Clicks.dropCarried(p);
        }
    }

    @Override public String name() { return "굽기"; }
    @Override public String detail() { return sub != null ? sub.detail() : detail; }

    public static Predicate<ItemStack> fuel() {
        return s -> !s.isEmpty() && (s.is(Items.COAL) || s.is(Items.CHARCOAL) || s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS_THAT_BURN)
                || s.is(Items.COAL_BLOCK) || s.is(Items.STICK) || s.is(Items.LAVA_BUCKET));
    }

    @Override
    public S tick(Bot bot) {
        LocalPlayer p = bot.p();
        ClientLevel l = bot.level();
        if (sub != null) {
            S s = sub.tick(bot);
            if (s == S.RUNNING) return s;
            sub = null;
            if (s == S.FAILED) return S.FAILED;
        }
        int have = Inv.count(p, output);
        if (wait > 0) { wait--; return S.RUNNING; }
        if (multiN < 0) {
            int items = Math.min(count - have, Inv.count(p, input));
            int coal = Inv.count(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL));
            int cobble = Math.max(Inv.count(p, Items.COBBLESTONE), Inv.count(p, Items.COBBLED_DEEPSLATE));
            multiN = Math.min(Math.min(6, (items + 3) / 4), Math.min(coal, Inv.count(p, Items.FURNACE) + cobble / 8));
            // 철을 구울 때 날고기도 화로 하나를 더 놓고 같이 구움 (따로 서서 기다리지 않게)
            if (multiN > 1 && output == Items.IRON_INGOT && coal > multiN && Inv.count(p, Items.FURNACE) + cobble / 8 > multiN) {
                Item best = null;
                for (Item m : new Item[]{Items.PORKCHOP, Items.BEEF, Items.MUTTON, Items.CHICKEN}) if (Inv.count(p, m) >= 2 && (best == null || Inv.count(p, m) > Inv.count(p, best))) best = m;
                if (best != null) { side = best; multiN++; }
            }
            // 양털·고기처럼 종류가 섞이면 한 칸에 안 들어가므로 하나로
            if (multiN > 1 && p.containerMenu == p.inventoryMenu) bot.log("화로 " + multiN + "개로 동시에 굽기 (" + items + "개)");
        }
        if (multiN > 1) return multiTick(bot, p, l);
        if (!(p.containerMenu instanceof AbstractFurnaceMenu fm)) {
            if (have >= count || done) {
                if (placed != null && ++pickTicks < 100) {
                    detail = "화로 다시 챙기는 중";
                    if (!Placer.pickUp(bot, placed, Blocks.FURNACE, Items.FURNACE)) return S.RUNNING;
                }
                return have > 0 ? S.DONE : S.FAILED;
            }
            if (Inv.count(p, input) == 0) return have > 0 ? S.DONE : S.FAILED;
            if (p.containerMenu != p.inventoryMenu) { p.closeContainer(); return S.RUNNING; }
            if (furnace == null || !l.getBlockState(furnace).is(Blocks.FURNACE)) furnace = Placer.near(l, p, Blocks.FURNACE, 4.4);
            if (furnace == null) {
                BlockPos far = Placer.near(l, p, Blocks.FURNACE, 14);
                if (far != null) {
                    detail = "화로로 가는 중";
                    Nav.R nr = bot.nav.go(new Goal.Reach(far, 3.5));
                    if (nr != Nav.R.FAILED) return S.RUNNING;
                    bot.nav.stop();
                }
                if (!Inv.has(p, Items.FURNACE)) {
                    sub = new CraftTask(Items.FURNACE, 1);
                    return S.RUNNING;
                }
                detail = "화로 놓는 중";
                furnace = Placer.placeNear(bot, Items.FURNACE);
                if (furnace != null) placed = furnace;
                if (furnace != null) wait = 3;
                if (furnace == null && ++tries > 5 && dug < 6 && makeRoom(bot, p, l)) return S.RUNNING;
                if (furnace == null && tries > 80 + dug * 20) return S.FAILED;
                return S.RUNNING;
            }
            detail = "화로 여는 중";
            Placer.open(bot, furnace);
            wait = 4;
            if (++tries > 80) return S.FAILED;
            return S.RUNNING;
        }
        // 화로 안: 0 재료, 1 연료, 2 결과
        ItemStack res = fm.getSlot(2).getItem();
        if (!res.isEmpty()) Clicks.click(p, 2, 0, ClickType.QUICK_MOVE);
        have = Inv.count(p, output);
        int need = count - have;
        ItemStack in = fm.getSlot(0).getItem();
        detail = output.getDescription().getString() + " 굽는 중 (" + have + "/" + count + ")";
        if (need <= 0) {
            // 화로를 다시 캘 때 안의 물건이 떨어져 잃지 않게 모두 꺼냄
            for (int sl = 0; sl <= 2; sl++) if (!fm.getSlot(sl).getItem().isEmpty()) Clicks.click(p, sl, 0, ClickType.QUICK_MOVE);
            Clicks.dropCarried(p);
            p.closeContainer();
            done = true;
            return S.RUNNING;
        }
        if (in.isEmpty()) {
            int src = Clicks.findInvSlot(p, input);
            if (src < 0) {
                if (fm.isLit()) return S.RUNNING;
                for (int sl = 0; sl <= 2; sl++) if (!fm.getSlot(sl).getItem().isEmpty()) Clicks.click(p, sl, 0, ClickType.QUICK_MOVE);
                p.closeContainer();
                done = true;
                return S.RUNNING;
            }
            Clicks.click(p, src, 0, ClickType.PICKUP);
            int n = Math.min(need, p.containerMenu.getCarried().getCount());
            for (int i = 0; i < n; i++) Clicks.click(p, 0, 1, ClickType.PICKUP);
            Clicks.click(p, src, 0, ClickType.PICKUP);
            Clicks.dropCarried(p);
            wait = 2;
            return S.RUNNING;
        }
        ItemStack fuelSlot = fm.getSlot(1).getItem();
        if (fuelSlot.isEmpty() && !fm.isLit()) {
            // 석탄 1개 = 8개, 판자 1개 = 1.5개
            int src = Clicks.findInvSlot(p, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL));
            int n;
            if (src >= 0) n = (int) Math.ceil(in.getCount() / 8.0);
            else {
                src = Clicks.findInvSlot(p, fuel());
                n = (int) Math.ceil(in.getCount() / 1.5);
            }
            if (src < 0) { bot.log("연료 없음"); p.closeContainer(); return S.FAILED; }
            Clicks.click(p, src, 0, ClickType.PICKUP);
            n = Math.min(n, p.containerMenu.getCarried().getCount());
            for (int i = 0; i < n; i++) Clicks.click(p, 1, 1, ClickType.PICKUP);
            Clicks.click(p, src, 0, ClickType.PICKUP);
            Clicks.dropCarried(p);
            wait = 2;
            return S.RUNNING;
        }
        // 굽는 중 — 기다림
        if (!fm.isLit() && fuelSlot.isEmpty()) idle++;
        wait = 10;
        return S.RUNNING;
    }
}
