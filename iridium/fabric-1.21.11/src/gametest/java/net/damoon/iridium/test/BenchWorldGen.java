package net.damoon.iridium.test;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 벤치마크용 월드를 한 번 만들어 저장합니다 (-Diridium.benchgen=<저장할 폴더> 일 때만).
 * 보통 월드(고정 시드)를 만들고, 벤치마크 위치(0, 0) 주변 렌더 거리 12 안의 청크가 다 생성될 때까지 기다린 뒤 복사합니다.
 * 실제 측정은 Iridium의 Bench(-Diridium.bench)가 이 월드를 열어서 합니다.
 */
public class BenchWorldGen implements FabricClientGameTest {
    private static final Logger LOG = LoggerFactory.getLogger("Iridium 벤치 월드");
    private static final String OUT = System.getProperty("iridium.benchgen");
    private static final String SEED = System.getProperty("iridium.bench.seed", "damoon");

    @Override
    public void runTest(ClientGameTestContext ctx) {
        if (OUT == null || OUT.isEmpty()) return;
        ctx.runOnClient(mc -> {
            mc.options.renderDistance().set(12);
            mc.options.simulationDistance().set(8);
        });
        TestWorldSave save;
        try (TestSingleplayerContext sp = ctx.worldBuilder()
                .adjustSettings(c -> {
                    c.setWorldType(new WorldCreationUiState.WorldTypeEntry(
                            c.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
                    c.setSeed(SEED);
                    c.setGenerateStructures(false);
                })
                .create()) {
            TestServerContext server = sp.getServer();
            server.runCommand("time set 6000");
            server.runCommand("gamemode creative @a");
            server.runCommand("execute positioned 0 0 0 positioned over motion_blocking run tp @a ~ ~10 ~ 0 5");
            // 렌더 거리 12 + 여유(-13~13 청크)를 서버에서 미리 생성 (forceload 는 한 번에 최대 256청크라 9x9로 나눠서)
            for (int x = -13; x <= 5; x += 9) {
                for (int z = -13; z <= 5; z += 9) {
                    server.runCommand(String.format("forceload add %d %d %d %d", x * 16, z * 16, (x + 8) * 16, (z + 8) * 16));
                }
            }
            // 서버에서 -13~13 청크가 모두 생성될 때까지 (최대 20분)
            long t0 = System.nanoTime();
            for (int i = 0; i < 1200; i++) {
                int loaded = server.computeOnServer(srv -> {
                    int n = 0;
                    for (int x = -13; x <= 13; x++)
                        for (int z = -13; z <= 13; z++)
                            if (srv.overworld().getChunkSource().getChunkNow(x, z) != null) n++;
                    return n;
                });
                if (loaded >= 27 * 27) break;
                if (i % 30 == 0) LOG.info("생성된 청크 {}/{}", loaded, 27 * 27);
                ctx.waitTicks(20);
            }
            LOG.info("청크 생성 {}초", (System.nanoTime() - t0) / 1_000_000_000L);
            server.runCommand("forceload remove all");
            ctx.waitTicks(40);
            save = sp.getWorldSave();
        }
        Path from = save.getSaveDirectory(), to = Path.of(OUT);
        try (var paths = Files.walk(from)) {
            for (Path p : (Iterable<Path>) paths::iterator) {
                if (p.getFileName().toString().equals("session.lock")) continue;
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        LOG.info("벤치마크 월드 저장: {}", to);
    }
}
