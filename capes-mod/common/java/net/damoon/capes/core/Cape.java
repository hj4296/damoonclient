package net.damoon.capes.core;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 공식 망토 하나 (assets/allcapes/capes.txt 의 한 줄) */
public final class Cape {
    /** textures.minecraft.net 텍스처 해시 (앞자리 0이 빠져 64자보다 짧을 수 있음) */
    public final String hash;
    /** 서버·설정에 쓰는 키: 해시를 앞에 0을 채워 64자로 맞춘 값 */
    public final String key;
    public final String name;
    public final String english;

    private Cape(String hash, String name, String english) {
        this.hash = hash;
        this.key = key(hash);
        this.name = name;
        this.english = english;
    }

    public String url() {
        return "https://textures.minecraft.net/texture/" + hash;
    }

    public static String key(String hash) {
        StringBuilder sb = new StringBuilder(64);
        for (int i = hash.length(); i < 64; i++) sb.append('0');
        return sb.append(hash).toString();
    }

    /* ---------- 목록 ---------- */

    private static List<Cape> all = Collections.emptyList();
    private static Map<String, Cape> byKey = Collections.emptyMap();

    public static List<Cape> all() {
        return all;
    }

    /** 키(64자)로 찾기. 없으면 null */
    public static Cape byKey(String key) {
        return key == null ? null : byKey.get(key);
    }

    static void load() {
        List<Cape> list = new ArrayList<Cape>();
        Map<String, Cape> map = new LinkedHashMap<String, Cape>();
        InputStream in = Cape.class.getResourceAsStream("/assets/allcapes/capes.txt");
        if (in != null) {
            try {
                BufferedReader r = new BufferedReader(new InputStreamReader(in, Charset.forName("UTF-8")));
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (line.isEmpty() || line.startsWith("#")) continue;
                    String[] p = line.split("\\|");
                    if (p.length < 3 || !p[0].matches("[0-9a-f]{32,64}")) continue;
                    Cape c = new Cape(p[0], p[1], p[2]);
                    if (map.containsKey(c.key)) continue;
                    list.add(c);
                    map.put(c.key, c);
                }
            } catch (Exception e) {
                Capes.log("망토 목록을 읽지 못했습니다", e);
            } finally {
                try { in.close(); } catch (Exception ignored) {}
            }
        }
        all = Collections.unmodifiableList(list);
        byKey = map;
    }
}
