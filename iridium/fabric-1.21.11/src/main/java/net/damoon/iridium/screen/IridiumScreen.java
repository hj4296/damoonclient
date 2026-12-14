package net.damoon.iridium.screen;

import com.mojang.serialization.Codec;
import net.damoon.iridium.Iridium;
import net.damoon.iridium.IridiumConfig;
import net.damoon.iridium.Stats;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.CommonColors;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Iridium 설정 화면 (게임 기본 설정 화면과 같은 모양) */
public class IridiumScreen extends OptionsSubScreen {
    private final IridiumConfig cfg = IridiumConfig.INSTANCE;
    private StringWidget statsLine;

    private OptionInstance<Boolean> master;
    private OptionInstance<Boolean> faceToggle, regionToggle, leafToggle, terrainOccToggle, occlusionToggle;
    private final boolean leafAtOpen = IridiumConfig.INSTANCE.leafCullingActive();
    /** 가림 컬링을 새로 켜면 가리개 상자를 만들려고 지형을 다시 만듦 */
    private final boolean terrainOccAtOpen = IridiumConfig.INSTANCE.terrainOcclusionActive();
    /** 화면을 열 때의 "지형 묶어 그리기" 값 (닫을 때 바뀌었으면 지형을 다시 만듦) */
    private final boolean regionAtOpen = IridiumConfig.INSTANCE.regionRenderingActive();
    private OptionInstance<Boolean> entityToggle, playersToggle, blockEntityToggle, signToggle, particleToggle, fpsToggle, pollToggle, modelFaceToggle, tickFastToggle, tickCullToggle;
    private OptionInstance<Integer> entitySlider, blockEntitySlider, signSlider, particleSlider, fpsSlider;

    public IridiumScreen(Screen parent) {
        super(parent, net.minecraft.client.Minecraft.getInstance().options, Component.translatable("iridium.title"));
    }

    @Override
    protected void addTitle() {
        this.layout.setHeaderHeight(46);
        LinearLayout header = this.layout.addToHeader(LinearLayout.vertical().spacing(6));
        header.addChild(new StringWidget(this.title, this.font), LayoutSettings::alignHorizontallyCenter);
        this.statsLine = header.addChild(new StringWidget(statsText(), this.font), LayoutSettings::alignHorizontallyCenter);
        this.statsLine.setMaxWidth(this.width - 20);
    }

    @Override
    protected void addOptions() {
        master = toggle("iridium.option.enabled", cfg.enabled, v -> cfg.enabled = v);
        faceToggle = toggle("iridium.option.facecull", cfg.faceCulling, v -> cfg.faceCulling = v);
        regionToggle = toggle("iridium.option.region", cfg.regionRendering, v -> cfg.regionRendering = v);
        leafToggle = toggle("iridium.option.leaves", cfg.leafCulling, v -> cfg.leafCulling = v);
        terrainOccToggle = toggle("iridium.option.terrainocc", cfg.terrainOcclusion, v -> cfg.terrainOcclusion = v);
        occlusionToggle = toggle("iridium.option.occlusion", cfg.occlusionCulling, v -> cfg.occlusionCulling = v);
        modelFaceToggle = toggle("iridium.option.modelface", cfg.entityFaceCulling, v -> cfg.entityFaceCulling = v);
        tickFastToggle = toggle("iridium.option.tickfast", cfg.entityTickFast, v -> cfg.entityTickFast = v);
        tickCullToggle = toggle("iridium.option.tickcull", cfg.entityTickCulling, v -> cfg.entityTickCulling = v);
        entityToggle = toggle("iridium.option.entity", cfg.entityCulling, v -> cfg.entityCulling = v);
        entitySlider = slider("iridium.option.entity.distance", "iridium.unit.blocks", 2, 16, 8, cfg.entityDistance, v -> cfg.entityDistance = v);
        playersToggle = toggle("iridium.option.players", cfg.alwaysRenderPlayers, v -> cfg.alwaysRenderPlayers = v);
        blockEntityToggle = toggle("iridium.option.blockentity", cfg.blockEntityCulling, v -> cfg.blockEntityCulling = v);
        blockEntitySlider = slider("iridium.option.blockentity.distance", "iridium.unit.blocks", 2, 16, 8, cfg.blockEntityDistance, v -> cfg.blockEntityDistance = v);
        signToggle = toggle("iridium.option.sign", cfg.signTextCulling, v -> cfg.signTextCulling = v);
        signSlider = slider("iridium.option.sign.distance", "iridium.unit.blocks", 1, 16, 4, cfg.signTextDistance, v -> cfg.signTextDistance = v);
        particleToggle = toggle("iridium.option.particles", cfg.particleLimit, v -> cfg.particleLimit = v);
        particleSlider = slider("iridium.option.particles.max", "iridium.unit.count", 1, 32, 500, cfg.maxParticles, v -> cfg.maxParticles = v);
        fpsToggle = toggle("iridium.option.fps", cfg.unfocusedFpsLimit, v -> cfg.unfocusedFpsLimit = v);
        pollToggle = toggle("iridium.option.polling", cfg.lightEventPolling, v -> cfg.lightEventPolling = v);
        fpsSlider = slider("iridium.option.fps.value", "iridium.unit.fps", 1, 12, 5, cfg.unfocusedFps, v -> cfg.unfocusedFps = v);

        this.list.addBig(master);
        if (!net.damoon.iridium.IridiumMixinPlugin.TERRAIN_REPLACED) {
            this.list.addHeader(Component.translatable("iridium.header.terrain"));
            this.list.addSmall(faceToggle, regionToggle);
            this.list.addSmall(leafToggle, terrainOccToggle);
        }
        this.list.addHeader(Component.translatable("iridium.header.entity"));
        this.list.addSmall(entityToggle, entitySlider);
        this.list.addSmall(playersToggle, occlusionToggle);
        // Lithium 등 엔티티 물리를 최적화하는 모드가 있으면 그 모드에 맡겨서 버튼을 숨김
        if (net.damoon.iridium.IridiumMixinPlugin.TICK_REPLACED) this.list.addSmall(modelFaceToggle, tickCullToggle);
        else {
            this.list.addSmall(modelFaceToggle, tickFastToggle);
            this.list.addSmall(tickCullToggle);
        }
        this.list.addHeader(Component.translatable("iridium.header.blockentity"));
        this.list.addSmall(blockEntityToggle, blockEntitySlider);
        this.list.addSmall(signToggle, signSlider);
        this.list.addHeader(Component.translatable("iridium.header.particles"));
        this.list.addSmall(particleToggle, particleSlider);
        this.list.addHeader(Component.translatable("iridium.header.fps"));
        this.list.addSmall(fpsToggle, fpsSlider);
        this.list.addSmall(pollToggle);
        refreshActive();
    }

    @Override
    protected void addFooter() {
        LinearLayout footer = this.layout.addToFooter(LinearLayout.horizontal().spacing(8));
        footer.addChild(Button.builder(Component.translatable("iridium.reset"), b -> {
            IridiumConfig.INSTANCE = new IridiumConfig();
            IridiumConfig.save();
            this.minecraft.setScreen(new IridiumScreen(this.lastScreen));
        }).width(150).build());
        footer.addChild(Button.builder(CommonComponents.GUI_DONE, b -> this.onClose()).width(150).build());
    }

    /** 켬/끔에 따라 딸린 슬라이더를 흐리게 */
    private void refreshActive() {
        if (this.list == null) return;
        boolean on = cfg.enabled;
        setActive(faceToggle, on);
        setActive(regionToggle, on);
        setActive(leafToggle, on);
        setActive(terrainOccToggle, on);
        setActive(occlusionToggle, on && !net.damoon.iridium.cull.Occlusion.YIELD);
        setActive(entityToggle, on);
        setActive(entitySlider, on && cfg.entityCulling);
        setActive(playersToggle, on && cfg.entityCulling);
        setActive(blockEntityToggle, on);
        setActive(blockEntitySlider, on && cfg.blockEntityCulling);
        setActive(signToggle, on);
        setActive(signSlider, on && cfg.signTextCulling);
        setActive(particleToggle, on);
        setActive(particleSlider, on && cfg.particleLimit);
        setActive(fpsToggle, on && !Iridium.DYNAMIC_FPS_LOADED);
        setActive(pollToggle, on);
        setActive(modelFaceToggle, on);
        setActive(tickFastToggle, on);
        setActive(tickCullToggle, on && !net.damoon.iridium.cull.Occlusion.YIELD);
        setActive(fpsSlider, on && cfg.unfocusedFpsLimit && !Iridium.DYNAMIC_FPS_LOADED);
        if (Iridium.DYNAMIC_FPS_LOADED) {
            AbstractWidget w = this.list.findOption(fpsToggle);
            if (w != null) w.setTooltip(Tooltip.create(Component.translatable("iridium.option.fps.dynamicfps")));
        }
    }

    private void setActive(OptionInstance<?> option, boolean active) {
        AbstractWidget w = this.list.findOption(option);
        if (w != null) w.active = active;
    }

    private OptionInstance<Boolean> toggle(String key, boolean value, Consumer<Boolean> set) {
        return OptionInstance.createBoolean(key, OptionInstance.cachedConstantTooltip(Component.translatable(key + ".tooltip")), value, v -> {
            set.accept(v);
            refreshActive();
        });
    }

    /** 슬라이더: 칸 min..max, 한 칸 = step, 표시 단위는 unitKey */
    private OptionInstance<Integer> slider(String key, String unitKey, int min, int max, int step, int value, IntConsumer set) {
        int snapped = Math.max(min, Math.min(max, Math.round(value / (float) step))) * step;
        return new OptionInstance<>(
                key,
                OptionInstance.cachedConstantTooltip(Component.translatable(key + ".tooltip")),
                (caption, v) -> Options.genericValueLabel(caption, Component.translatable(unitKey, v)),
                new OptionInstance.IntRange(min, max).xmap(i -> i * step, v -> v / step, true),
                Codec.intRange(min * step, max * step),
                snapped,
                v -> set.accept(v));
    }

    private Component statsText() {
        if (this.minecraft == null || this.minecraft.level == null) return Component.translatable("iridium.stats.nolevel").withColor(CommonColors.GRAY);
        if (!cfg.enabled) return Component.translatable("iridium.stats.off").withColor(CommonColors.GRAY);
        return Component.translatable("iridium.stats", Stats.lastEntities, Stats.lastBlockEntities, Stats.lastSignTexts, Stats.lastParticlesPerSecond)
                .withColor(0xFF9FE8D8);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.statsLine != null) {
            this.statsLine.setMessage(statsText());
            this.statsLine.setX((this.width - this.statsLine.getWidth()) / 2);
        }
    }

    @Override
    public void removed() {
        super.removed();
        IridiumConfig.save();
        // 지형 묶어 그리기를 바꿨으면 지형 조각을 모두 다시 만듦 (정점 위치 기준이 달라짐)
        boolean rebuild = regionAtOpen != IridiumConfig.INSTANCE.regionRenderingActive() || leafAtOpen != IridiumConfig.INSTANCE.leafCullingActive()
                || (!terrainOccAtOpen && IridiumConfig.INSTANCE.terrainOcclusionActive());
        if (rebuild && this.minecraft != null && this.minecraft.levelRenderer != null) {
            this.minecraft.levelRenderer.allChanged();
        }
    }
}
