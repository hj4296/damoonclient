package net.damoon.bot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;

/**
 * 파이레이: F3 원그래프의 blockEntities 조각이 커지는 방향에 스포너·상자가 있다는 걸 이용하는 스피드런 기술.
 * 화면엔 실제 F3 원그래프를 띄우고, 봇은 그래프 픽셀 대신 그 그래프가 세는 것(불러온 청크의 블록 엔티티)을 바로 읽음.
 */
public final class PieRay {
    private PieRay() {}
    private static int cacheTick = -1000;
    private static BlockPos cached;
    private static EntityType<?> cachedType;
    private static boolean shown;

    public static BlockPos find(Bot bot, EntityType<?> type) {
        if (type == cachedType && bot.ticks - cacheTick < 20) return cached;
        cacheTick = bot.ticks;
        cachedType = type;
        cached = null;
        show(bot);
        ClientLevel l = bot.level();
        BlockPos me = bot.p().blockPosition();
        int r = Minecraft.getInstance().options.getEffectiveRenderDistance();
        double bd = 1e18;
        for (int cx = -r; cx <= r; cx++) for (int cz = -r; cz <= r; cz++) {
            int x = (me.getX() >> 4) + cx, z = (me.getZ() >> 4) + cz;
            if (!l.hasChunk(x, z)) continue;
            for (BlockEntity be : l.getChunk(x, z).getBlockEntities().values()) {
                if (!(be instanceof SpawnerBlockEntity sp)) continue;
                Entity e = sp.getSpawner().getOrCreateDisplayEntity(l, be.getBlockPos());
                if (e == null || e.getType() != type) continue;
                double d = be.getBlockPos().distSqr(me);
                if (d < bd) { bd = d; cached = be.getBlockPos().immutable(); }
            }
        }
        return cached;
    }

    private static void show(Bot bot) {
        var dbg = Minecraft.getInstance().getDebugOverlay();
        if (!dbg.showProfilerChart()) dbg.toggleProfilerChart();
        if (!shown) bot.log("파이레이: F3 원그래프로 스포너 방향 찾기");
        shown = true;
    }

    public static void hide(Bot bot) {
        if (!shown) return;
        shown = false;
        var dbg = Minecraft.getInstance().getDebugOverlay();
        if (dbg.showDebugScreen()) dbg.toggleOverlay();
    }
}
