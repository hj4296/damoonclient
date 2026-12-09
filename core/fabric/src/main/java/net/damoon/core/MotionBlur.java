package net.damoon.core;

import com.mojang.blaze3d.pipeline.RenderTarget;
//#if MC >= 1.21.5
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.textures.GpuTexture;
//#endif
import net.damoon.core.common.Blur;
import net.damoon.core.common.Cfg;
import net.damoon.core.common.Damoon;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLCapabilities;

import java.nio.ByteBuffer;

/**
//#if MC < 1.21.5
 * 모션 블러: 월드(손 포함)를 다 그린 직후, GUI를 그리기 전에
//#else
 * 모션 블러: 월드(손 포함)를 다 그린 직후, GUI를 그리기 전에
//#endif
 * "누적 화면 = 지금 화면 × (1 − a) + 누적 화면 × a" 를 만들고 그걸 화면에 다시 그려요.
 * 화면을 CPU로 읽거나 복사하지 않고 전체 화면 그리기 두 번으로 끝나서 가벼움.
 * 게임 렌더러와 섞이지 않게 자기 셰이더·VAO·샘플러·텍스처를 쓰고, 바꾼 GL 상태는 모두 원래대로 되돌려요.
 */
public final class MotionBlur {
    private static final String VERT = "#version 150\n"
            + "out vec2 uv;\n"
            + "void main() {\n"
            + "  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n"
            + "  uv = p;\n"
            + "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
            + "}\n";
    private static final String FRAG = "#version 150\n"
            + "uniform sampler2D src;\n"
            + "in vec2 uv;\n"
            + "out vec4 color;\n"
            + "void main() {\n"
            + "  color = vec4(texture(src, uv).rgb, 1.0);\n"
            + "}\n";
    private static final int CLAMP_TO_EDGE = 0x812F, TEXTURE_MAX_LEVEL = 0x813D, BLEND_COLOR = 0x8005;

    private static int program, vao, sampler, accTex, accFbo, tw, th;
//#if MC >= 1.21.5
    /** 게임 화면 색 텍스처를 붙인 우리 프레임버퍼 (1.21.11은 RenderTarget에 GL 번호가 없음) */
    private static int mainFbo, mainFboTex;
//#endif
    private static boolean valid, broken, samplers;
    private static final float[] BLEND = new float[4];
    private static final int[] VIEWPORT = new int[4];

    private MotionBlur() {}

    /** GameRenderer.render 안에서 renderLevel 바로 뒤 (렌더 스레드) */
    public static void afterLevel(Minecraft mc) {
        if (broken || !Cfg.on("motionblur") || mc.level == null) {
            release();
            return;
        }
        try {
            RenderTarget rt = mc.getMainRenderTarget();
            int w = rt.width, h = rt.height;
            if (w <= 0 || h <= 0) return;
//#if MC < 1.21.5
//#if MC >= 1.16
            int mainFbo = rt.frameBufferId, mainTex = rt.getColorTextureId();
//#else
            int mainFbo = rt.frameBufferId, mainTex = rt.colorTextureId;
//#endif
            if (mainFbo <= 0 || mainTex <= 0) return;
//#else
            GpuTexture color = rt.getColorTexture();
            if (!(color instanceof GlTexture) || color.isClosed()) return;
            int mainTex = ((GlTexture) color).glId();
            int mainFbo = attach(mainTex);
//#endif
            run(mainFbo, mainTex, w, h);
        } catch (Throwable t) {
            broken = true;
            Damoon.log("모션 블러를 끕니다", t);
            try {
                release();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void run(int mainFbo, int mainTex, int w, int h) {
        // ---- 지금 상태 기억 ----
        int drawFb = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int readFb = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int prog = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int vertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int unit = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        if (program == 0) setup();
        int boundSampler = samplers ? GL11.glGetInteger(GL33.GL_SAMPLER_BINDING) : 0;
        int unpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEWPORT);
        int vx = VIEWPORT[0], vy = VIEWPORT[1], vw = VIEWPORT[2], vh = VIEWPORT[3];
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        boolean stencil = GL11.glIsEnabled(GL11.GL_STENCIL_TEST);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcA = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), dstA = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        int eqRgb = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB), eqA = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);
        GL11.glGetFloatv(BLEND_COLOR, BLEND);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            if (accTex == 0 || w != tw || h != th) allocate(w, h);
            float a = Blur.frame();
            boolean mix = valid && a > 0.01f;

            if (samplers) GL33.glBindSampler(0, sampler);
            GL20.glUseProgram(program);
            GL30.glBindVertexArray(vao);
            GL11.glViewport(0, 0, w, h);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);

            // 1) 누적 = 지금 × (1 − a) + 누적 × a   (처음엔 그대로 복사)
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accFbo);
            if (mix) {
                GL11.glEnable(GL11.GL_BLEND);
                GL14.glBlendFuncSeparate(GL14.GL_ONE_MINUS_CONSTANT_ALPHA, GL14.GL_CONSTANT_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
                GL14.glBlendColor(0f, 0f, 0f, a);
            } else {
                GL11.glDisable(GL11.GL_BLEND);
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, mainTex);
            GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

            // 2) 화면 = 누적 (화면의 알파는 그대로)
            if (mix) {
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainFbo);
                GL11.glEnable(GL11.GL_BLEND);
                GL14.glBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ZERO, GL11.GL_ONE);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, accTex);
                GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
            }
            valid = true;
        } finally {
            // ---- 되돌리기 ----
            GL14.glBlendColor(BLEND[0], BLEND[1], BLEND[2], BLEND[3]);
            GL14.glBlendFuncSeparate(srcRgb, dstRgb, srcA, dstA);
            GL20.glBlendEquationSeparate(eqRgb, eqA);
            set(GL11.GL_BLEND, blend);
            set(GL11.GL_DEPTH_TEST, depth);
            set(GL11.GL_CULL_FACE, cull);
            set(GL11.GL_SCISSOR_TEST, scissor);
            set(GL11.GL_STENCIL_TEST, stencil);
            GL11.glViewport(vx, vy, vw, vh);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, unpack);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
            if (samplers) GL33.glBindSampler(0, boundSampler);
            GL13.glActiveTexture(unit);
            GL30.glBindVertexArray(vertexArray);
            GL20.glUseProgram(prog);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, drawFb);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFb);
        }
    }

//#if MC >= 1.21.5
    /** 게임 화면 색 텍스처를 우리 프레임버퍼에 붙임 (텍스처가 바뀌면 다시) */
    private static int attach(int colorId) {
        if (mainFbo != 0 && mainFboTex == colorId) return mainFbo;
        int prevDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        if (mainFbo == 0) mainFbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, mainFbo);
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, colorId, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, prevDraw);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
            GL30.glDeleteFramebuffers(mainFbo);
            mainFbo = 0;
            mainFboTex = 0;
            throw new IllegalStateException("화면 프레임버퍼를 만들 수 없음: 0x" + Integer.toHexString(status));
        }
        mainFboTex = colorId;
        valid = false;
        return mainFbo;
    }

//#endif
    private static void set(int cap, boolean on) {
        if (on) GL11.glEnable(cap);
        else GL11.glDisable(cap);
    }

    private static void setup() {
        GLCapabilities caps = GL.getCapabilities();
        samplers = caps.OpenGL33 || caps.GL_ARB_sampler_objects;
        int vs = shader(GL20.GL_VERTEX_SHADER, VERT), fs = shader(GL20.GL_FRAGMENT_SHADER, FRAG);
        int p = GL20.glCreateProgram();
        GL20.glAttachShader(p, vs);
        GL20.glAttachShader(p, fs);
        GL30.glBindFragDataLocation(p, 0, "color");
        GL20.glLinkProgram(p);
        GL20.glDeleteShader(vs);
        GL20.glDeleteShader(fs);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetProgramInfoLog(p);
            GL20.glDeleteProgram(p);
            throw new IllegalStateException("셰이더 연결 실패: " + log);
        }
        int prev = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(p);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "src"), 0);
        GL20.glUseProgram(prev);
        program = p;
        vao = GL30.glGenVertexArrays();
        if (samplers) {
            // 텍스처 자체 설정과 상관없이 늘 같은 방식으로 읽도록 (밉맵 없음, 가장자리 고정)
            sampler = GL33.glGenSamplers();
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_S, CLAMP_TO_EDGE);
            GL33.glSamplerParameteri(sampler, GL11.GL_TEXTURE_WRAP_T, CLAMP_TO_EDGE);
        }
    }

    private static int shader(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == GL11.GL_FALSE) {
            String log = GL20.glGetShaderInfoLog(s);
            GL20.glDeleteShader(s);
            throw new IllegalStateException("셰이더 컴파일 실패: " + log);
        }
        return s;
    }

    /** 누적 화면 텍스처 + 프레임버퍼 (창 크기에 맞춰) */
    private static void allocate(int w, int h) {
        if (accTex == 0) accTex = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, accTex);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, TEXTURE_MAX_LEVEL, 0);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        if (accFbo == 0) accFbo = GL30.glGenFramebuffers();
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, accFbo);
        GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, accTex, 0);
        int status = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER);
        if (status != GL30.GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("누적 화면을 만들 수 없음: 0x" + Integer.toHexString(status));
        tw = w;
        th = h;
        valid = false;
        Blur.reset();
    }

    /** 꺼졌을 때: 만든 GL 자원을 지우고 처음 상태로 */
    private static void release() {
        if (accFbo != 0) {
            GL30.glDeleteFramebuffers(accFbo);
            accFbo = 0;
        }
        if (accTex != 0) {
            GL11.glDeleteTextures(accTex);
            accTex = 0;
        }
        if (program != 0) {
            GL20.glDeleteProgram(program);
            program = 0;
        }
        if (vao != 0) {
            GL30.glDeleteVertexArrays(vao);
            vao = 0;
        }
        if (sampler != 0) {
            GL33.glDeleteSamplers(sampler);
            sampler = 0;
//#if MC >= 1.21.5
        }
        if (mainFbo != 0) {
            GL30.glDeleteFramebuffers(mainFbo);
            mainFbo = 0;
            mainFboTex = 0;
//#endif
        }
        valid = false;
        Blur.reset();
    }
}
