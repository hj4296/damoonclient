package net.damoon.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
//#if MC >= 26.4
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
//#else
import net.minecraft.client.renderer.texture.DynamicTexture;
//#endif
import net.minecraft.resources.Identifier;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 다문 코어의 그림·번역을 jar 에서 직접 읽음. 게임의 리소스 팩 시스템(Fabric API 의 리소스 로더)이 없어도
 * 모든 버전에서 로고·아이콘·키 이름이 나오게 함.
 */
public final class Assets {
    private static final Map<String, Identifier> IMAGES = new HashMap<>();
    private static final Map<String, Map<String, String>> LANGS = new HashMap<>();

    private Assets() {}

    /** textures/gui/&lt;이름&gt;.png 를 게임 그림으로 한 번만 등록하고 그 이름을 돌려줌 (그림 그리는 스레드에서) */
    public static Identifier image(String name) {
        Identifier id = IMAGES.get(name);
        if (id != null) return id;
        id = Identifier.fromNamespaceAndPath("damoon", "dyn/" + name);
        try (InputStream in = Assets.class.getResourceAsStream("/assets/damoon/textures/gui/" + name + ".png")) {
            if (in == null) throw new IllegalStateException("jar 안에 그림이 없음");
            NativeImage img = NativeImage.read(in);
            register(id, "damoon " + name, img);
        } catch (Exception e) {
            DamoonCore.LOG.warn("[Damoon] 그림 {} 을 불러오지 못했어요", name, e);
        }
        IMAGES.put(name, id);
        return id;
    }

    /** 게임 번역표에 다문 번역(키 이름 등)이 빠져 있으면 채운 표를 돌려줌 */
    public static Map<String, String> withOurs(Map<String, String> storage) {
        Map<String, String> ours = new HashMap<>(lang("en_us"));
        String code = languageCode();
        if (!"en_us".equals(code)) ours.putAll(lang(code));
        boolean missing = false;
        for (String k : ours.keySet()) {
            if (!storage.containsKey(k)) { missing = true; break; }
        }
        if (!missing) return storage;
        Map<String, String> m = new HashMap<>(storage);
        for (Map.Entry<String, String> e : ours.entrySet()) m.putIfAbsent(e.getKey(), e.getValue());
        return m;
    }

    private static String languageCode() {
        Minecraft mc = Minecraft.getInstance();
        String c = mc == null || mc.options == null ? null : mc.options.languageCode;
        return c == null ? "en_us" : c.toLowerCase(Locale.ROOT);
    }

    private static Map<String, String> lang(String code) {
        Map<String, String> m = LANGS.get(code);
        if (m != null) return m;
        m = Collections.emptyMap();
        try (InputStream in = Assets.class.getResourceAsStream("/assets/damoon/lang/" + code + ".json")) {
            if (in != null) {
                Map<String, String> read = new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8),
                        new TypeToken<Map<String, String>>() {}.getType());
                if (read != null) m = read;
            }
        } catch (Exception e) {
            DamoonCore.LOG.warn("[Damoon] 번역 {} 을 읽지 못했어요", code, e);
        }
        LANGS.put(code, m);
        return m;
    }

    /** 메모리 속 그림을 게임 텍스처로 등록 (같은 이름이면 바꿔 끼움) */
    static void register(Identifier id, String label, NativeImage img) {
//#if MC >= 26.4
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(TextureResources.from2dImage(() -> label, img)));
//#elseif MC >= 1.21.5
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> label, img));
//#else
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(img));
//#endif
    }
}
