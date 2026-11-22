package dev.pearlwarp;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.OptionalInt;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/** Dissolve a previously displayed world view into the live one; never move the camera through new cover. */
final class GlideHandoff implements AutoCloseable {
    private static final double RELEASE_TICKS = 1.6; // 80 ms at 20 TPS
    private static final Matrix4f IDENTITY = new Matrix4f();
    private static final Vector3f ZERO = new Vector3f();
    private static final RenderPipeline BLEND = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(Identifier.of("pearlwarp", "pipeline/landing_handoff"))
            .withVertexShader("core/screenquad").withFragmentShader(Identifier.of("pearlwarp", "core/landing_handoff"))
            .withSampler("PreviousView").withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false)
            .withColorWrite(true, false).withBlend(BlendFunction.TRANSLUCENT).build());

    private SimpleFramebuffer previous;
    private Vec3d savedCamera;
    private double releaseStart = Double.NaN;

    void remember(Framebuffer live, Vec3d camera) {
        if (!fits(live)) {
            close();
            previous = new SimpleFramebuffer("Pearl Warp: last visible glide frame", live.textureWidth, live.textureHeight, false);
        }
        RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(live.getColorAttachment(),
                previous.getColorAttachment(), 0, 0, 0, 0, 0, live.textureWidth, live.textureHeight);
        savedCamera = camera;
    }

    void interrupt(double now) {
        if (savedCamera != null && !releasing()) releaseStart = now;
    }

    Vec3d savedCamera() {
        return savedCamera;
    }

    boolean releasing() {
        return !Double.isNaN(releaseStart);
    }

    void composite(Framebuffer live, double now) {
        double t = Math.clamp((now - releaseStart) / RELEASE_TICKS, 0, 1);
        if (!fits(live) || t >= 1) {
            forget();
            return;
        }
        float opacity = (float) (1 - t * t * (3 - 2 * t));
        var transform = RenderSystem.getDynamicUniforms().write(IDENTITY, new Vector4f(1, 1, 1, opacity), ZERO, IDENTITY);
        try (var pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Pearl Warp: finish interrupted glide", live.getColorAttachmentView(), OptionalInt.empty())) {
            pass.setPipeline(BLEND);
            pass.setUniform("DynamicTransforms", transform);
            pass.bindTexture("PreviousView", previous.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            pass.draw(0, 3);
        }
    }

    private boolean fits(Framebuffer live) {
        return previous != null && previous.textureWidth == live.textureWidth && previous.textureHeight == live.textureHeight;
    }

    void forget() {
        savedCamera = null;
        releaseStart = Double.NaN;
    }

    @Override public void close() {
        forget();
        if (previous != null) {
            previous.delete();
            previous = null;
        }
    }
}
