package net.damoon.iridium.render;

/**
 * 셰이더 글을 GL 에 넘기기 직전에 결과가 같은 더 빠른 식으로 바꿉니다.
 *
 * 바닐라 셰이더 대부분은 정점마다 {@code ProjMat * ModelViewMat * vec4(...)} 를 계산하는데,
 * 왼쪽부터 계산되므로 정점마다 4x4 행렬끼리 곱셈(곱하기 64번)을 한 뒤 벡터를 곱합니다.
 * {@code ProjMat * (ModelViewMat * vec4(...))} 로 묶으면 행렬x벡터 두 번(곱하기 32번)으로 끝나고 결과는 같습니다.
 * 소프트웨어 그래픽(내장 그래픽·llvmpipe)이나 정점이 많은 장면에서 정점 처리 시간이 줄어듭니다.
 */
public final class ShaderPatch {
    private ShaderPatch() {}

    private static final String NEEDLE = "ProjMat * ModelViewMat * vec4(";

    public static String patch(String src) {
        if (src == null || !src.contains(NEEDLE)) return src;
        StringBuilder out = new StringBuilder(src.length() + 16);
        int from = 0;
        while (true) {
            int at = src.indexOf(NEEDLE, from);
            if (at < 0) break;
            int open = at + NEEDLE.length() - 1; // vec4 의 여는 괄호
            int close = matching(src, open);
            int next = close < 0 ? -1 : skipSpace(src, close + 1);
            // 식이 vec4(...) 바로 뒤에서 끝나는 경우(;)만 바꿈. 뒤에 + 같은 다른 계산이 붙으면 그대로 둠
            if (next < 0 || src.charAt(next) != ';') {
                out.append(src, from, at + NEEDLE.length());
                from = at + NEEDLE.length();
                continue;
            }
            out.append(src, from, at);
            out.append("ProjMat * (ModelViewMat * ").append(src, open - 4, close + 1).append(')');
            from = close + 1;
        }
        out.append(src, from, src.length());
        return out.toString();
    }

    private static int matching(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') depth++;
            else if (c == ')' && --depth == 0) return i;
            else if (c == ';' || c == '{' || c == '}') return -1;
        }
        return -1;
    }

    private static int skipSpace(String s, int i) {
        while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        return i < s.length() ? i : -1;
    }
}
