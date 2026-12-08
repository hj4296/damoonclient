package net.damoon.core.common;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.Charset;
import java.util.Map;
import java.util.Properties;

/**
 * config/damoon.properties 에 저장되는 설정 (세 버전 공통)
 *   on.&lt;모드&gt;=true|false
 *   set.&lt;모드&gt;.&lt;설정&gt;=값
 *   pos.&lt;HUD&gt;=x,y
 */
public final class Cfg {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Properties P = new Properties();
    private static File file;
    private static boolean dirty;
    private static long dirtyAt;

    private Cfg() {}

    static void load(File configDir) {
        file = new File(configDir, "damoon.properties");
        if (file.exists()) {
            Reader r = null;
            try {
                r = new InputStreamReader(new FileInputStream(file), UTF8);
                P.load(r);
            } catch (Exception e) {
                Damoon.log("설정을 읽지 못해 기본값을 씁니다", e);
            } finally {
                close(r);
            }
        } else {
            migrateJson(new File(configDir, "damoon.json"));
        }
        // 예전 설정 이름 옮기기
        if (P.getProperty("on.oldblock") != null) P.setProperty("set.oldanim.block", P.getProperty("on.oldblock"));
        if (P.getProperty("on.oldswing") != null) P.setProperty("set.oldanim.swing", P.getProperty("on.oldswing"));
        P.remove("on.oldblock");
        P.remove("on.oldswing");
        if (P.getProperty("zoomLevel") != null) {
            P.setProperty("set.zoom.level", P.getProperty("zoomLevel"));
            P.remove("zoomLevel");
        }
    }

    /** 패브릭 1.0.0 의 config/damoon.json → properties */
    @SuppressWarnings("deprecation")
    private static void migrateJson(File json) {
        if (!json.exists()) return;
        Reader r = null;
        try {
            r = new InputStreamReader(new FileInputStream(json), UTF8);
            JsonObject o = new JsonParser().parse(r).getAsJsonObject();
            if (o.has("enabled")) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("enabled").entrySet()) {
                    P.setProperty("on." + e.getKey(), String.valueOf(e.getValue().getAsBoolean()));
                }
            }
            if (o.has("positions")) {
                for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("positions").entrySet()) {
                    P.setProperty("pos." + e.getKey(), e.getValue().getAsJsonArray().get(0).getAsInt() + ","
                            + e.getValue().getAsJsonArray().get(1).getAsInt());
                }
            }
            if (o.has("zoomLevel")) P.setProperty("zoomLevel", String.valueOf(o.get("zoomLevel").getAsDouble()));
            dirty = true;
        } catch (Exception e) {
            Damoon.log("예전 설정(damoon.json)을 옮기지 못했습니다", e);
        } finally {
            close(r);
        }
    }

    /* ---------- 모드 켜기/끄기 ---------- */

    public static boolean on(String id) {
        String v = P.getProperty("on." + id);
        if (v != null) return Boolean.parseBoolean(v);
        Module m = Modules.get(id);
        return m != null && m.def;
    }

    public static void setOn(String id, boolean on) {
        P.setProperty("on." + id, String.valueOf(on));
        Damoon.onToggle(id, on);
        save();
    }

    public static void toggle(String id) {
        setOn(id, !on(id));
    }

    /* ---------- 설정 값 ---------- */

    private static Setting def(String mod, String set) {
        Module m = Modules.get(mod);
        return m == null ? null : m.setting(set);
    }

    public static double num(String mod, String set) {
        Setting s = def(mod, set);
        String v = P.getProperty("set." + mod + "." + set);
        if (v != null) {
            try {
                double d = Double.parseDouble(v);
                if (s == null) return d;
                return Math.max(s.min, Math.min(s.max, d));
            } catch (NumberFormatException ignored) {
            }
        }
        return s == null ? 0 : s.def;
    }

    public static int integer(String mod, String set) {
        return (int) Math.round(num(mod, set));
    }

    public static boolean flag(String mod, String set) {
        String v = P.getProperty("set." + mod + "." + set);
        if (v != null) return Boolean.parseBoolean(v) || "1".equals(v) || "1.0".equals(v);
        Setting s = def(mod, set);
        return s != null && s.def >= 0.5;
    }

    /** 모드가 켜져 있고 그 설정도 켜져 있는지 */
    public static boolean onAnd(String mod, String set) {
        return on(mod) && flag(mod, set);
    }

    public static void set(String mod, String set, double v) {
        Setting s = def(mod, set);
        if (s != null && s.type == Setting.Type.BOOL) {
            P.setProperty("set." + mod + "." + set, String.valueOf(v >= 0.5));
        } else {
            P.setProperty("set." + mod + "." + set, String.valueOf(v));
        }
        Damoon.onSetting(mod, set);
        saveLater();
    }

    /** 설정 파일에만 남기는 값 (모드 정의에 없는 것: 줌 배율, FPS 부스트 이전 값 등) */
    public static String raw(String key) {
        return P.getProperty(key);
    }

    public static void raw(String key, String value) {
        if (value == null) P.remove(key);
        else P.setProperty(key, value);
        saveLater();
    }

    public static double rawNum(String key, double def) {
        try {
            String v = P.getProperty(key);
            return v == null ? def : Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /* ---------- HUD 위치 ---------- */

    public static int[] pos(String id) {
        String v = P.getProperty("pos." + id);
        if (v == null) return null;
        try {
            String[] s = v.split(",");
            return new int[]{Integer.parseInt(s[0].trim()), Integer.parseInt(s[1].trim())};
        } catch (Exception e) {
            return null;
        }
    }

    public static void setPos(String id, int x, int y) {
        P.setProperty("pos." + id, x + "," + y);
        saveLater();
    }

    public static void resetHud() {
        for (Object k : P.keySet().toArray()) {
            String key = k.toString();
            if (key.startsWith("pos.") || key.endsWith(".scale")) P.remove(k);
        }
        save();
    }

    /* ---------- 저장 ---------- */

    /** 슬라이더를 끄는 동안 등 자주 바뀔 때: 잠시 뒤 한 번에 저장 */
    public static void saveLater() {
        dirty = true;
        dirtyAt = System.currentTimeMillis();
    }

    static void tick() {
        if (dirty && System.currentTimeMillis() - dirtyAt > 800) save();
    }

    public static synchronized void save() {
        dirty = false;
        if (file == null) return;
        Writer w = null;
        try {
            file.getParentFile().mkdirs();
            w = new OutputStreamWriter(new FileOutputStream(file), UTF8);
            P.store(w, "Damoon Client");
        } catch (Exception e) {
            Damoon.log("설정 저장 실패", e);
        } finally {
            close(w);
        }
    }

    private static void close(java.io.Closeable c) {
        if (c != null) try {
            c.close();
        } catch (Exception ignored) {
        }
    }
}
