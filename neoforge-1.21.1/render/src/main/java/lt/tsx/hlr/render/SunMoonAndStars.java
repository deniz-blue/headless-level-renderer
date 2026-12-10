package lt.tsx.hlr.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import lt.tsx.hlr.render.mixin.LevelRendererStarsInvoker;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

// The sunrise glow, sun, moon and stars of LevelRenderer.renderSky, which needs a client level and a player.
final class SunMoonAndStars implements AutoCloseable {
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON_PHASES = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");

    private @Nullable VertexBuffer stars;

    void draw(LevelSky sky, Matrix4f modelView, ByteBufferBuilder vertices) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        drawSunriseGlow(sky, vertices);

        RenderSystem.blendFuncSeparate(
            GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO
        );
        float clearness = 1.0F - sky.rainLevel();
        Matrix4f rotation = new Matrix4f().rotate(Axis.YP.rotationDegrees(-90.0F)).rotate(Axis.XP.rotationDegrees(sky.timeOfDay() * 360.0F));
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, clearness);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        drawSun(rotation, vertices);
        drawMoon(rotation, sky.moonPhase(), vertices);
        float starBrightness = sky.starBrightness() * clearness;
        if (starBrightness > 0.0F) drawStars(new Matrix4f(modelView).mul(rotation), starBrightness);

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    @Override
    public void close() {
        if (stars != null) stars.close();
        stars = null;
    }

    private static void drawSunriseGlow(LevelSky sky, ByteBufferBuilder vertices) {
        float[] colour = sky.sunriseColour();
        if (colour == null) return;
        Matrix4f rotation = new Matrix4f()
            .rotate(Axis.XP.rotationDegrees(90.0F))
            .rotate(Axis.ZP.rotationDegrees(Mth.sin(sky.timeOfDay() * Mth.TWO_PI) < 0.0F ? 180.0F : 0.0F))
            .rotate(Axis.ZP.rotationDegrees(90.0F));
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        BufferBuilder fan = new BufferBuilder(vertices, VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        fan.addVertex(rotation, 0.0F, 100.0F, 0.0F).setColor(colour[0], colour[1], colour[2], colour[3]);
        for (int step = 0; step <= 16; step++) {
            float angle = step * Mth.TWO_PI / 16.0F;
            float cos = Mth.cos(angle);
            fan.addVertex(rotation, Mth.sin(angle) * 120.0F, cos * 120.0F, -cos * 40.0F * colour[3]).setColor(colour[0], colour[1], colour[2], 0.0F);
        }
        BufferUploader.drawWithShader(fan.buildOrThrow());
    }

    private static void drawSun(Matrix4f rotation, ByteBufferBuilder vertices) {
        RenderSystem.setShaderTexture(0, SUN);
        BufferBuilder quad = new BufferBuilder(vertices, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        quad.addVertex(rotation, -30.0F, 100.0F, -30.0F).setUv(0.0F, 0.0F);
        quad.addVertex(rotation, 30.0F, 100.0F, -30.0F).setUv(1.0F, 0.0F);
        quad.addVertex(rotation, 30.0F, 100.0F, 30.0F).setUv(1.0F, 1.0F);
        quad.addVertex(rotation, -30.0F, 100.0F, 30.0F).setUv(0.0F, 1.0F);
        BufferUploader.drawWithShader(quad.buildOrThrow());
    }

    private static void drawMoon(Matrix4f rotation, int phase, ByteBufferBuilder vertices) {
        float left = (phase % 4) / 4.0F;
        float top = (phase / 4 % 2) / 2.0F;
        float right = left + 0.25F;
        float bottom = top + 0.5F;
        RenderSystem.setShaderTexture(0, MOON_PHASES);
        BufferBuilder quad = new BufferBuilder(vertices, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        quad.addVertex(rotation, -20.0F, -100.0F, 20.0F).setUv(right, bottom);
        quad.addVertex(rotation, 20.0F, -100.0F, 20.0F).setUv(left, bottom);
        quad.addVertex(rotation, 20.0F, -100.0F, -20.0F).setUv(left, top);
        quad.addVertex(rotation, -20.0F, -100.0F, -20.0F).setUv(right, top);
        BufferUploader.drawWithShader(quad.buildOrThrow());
    }

    private void drawStars(Matrix4f rotatedView, float brightness) {
        if (stars == null) {
            // drawStars reads nothing from its LevelRenderer, and a dedicated server has none.
            LevelRendererStarsInvoker generator = (LevelRendererStarsInvoker) UnsafeAllocation.withoutConstructor(LevelRenderer.class);
            stars = new VertexBuffer(VertexBuffer.Usage.STATIC);
            stars.bind();
            stars.upload(generator.hlr$drawStars(Tesselator.getInstance()));
        }
        RenderSystem.setShaderColor(brightness, brightness, brightness, brightness);
        FogRenderer.setupNoFog();
        stars.bind();
        stars.drawWithShader(rotatedView, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionShader());
        VertexBuffer.unbind();
    }
}
