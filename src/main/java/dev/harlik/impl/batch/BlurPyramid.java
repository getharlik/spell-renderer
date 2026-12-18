package dev.harlik.impl.batch;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.harlik.impl.gpu.FrameUniforms;
import dev.harlik.impl.gpu.SpellFrame;
import dev.harlik.impl.gpu.SpellPipelines;
import lombok.Getter;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * Copy of the framebuffer behind the glass, with a dual Kawase downsample chain stored in its mip levels.
 * Level 0 is the sharp background, every next level is half the size and roughly twice as blurred.
 * A render pass can't sample a texture it draws into, not even another mip level of it, so every level
 * is drawn into a scratch texture first and then copied into the pyramid.
 */
public class BlurPyramid {

    public static final BlurPyramid INSTANCE = new BlurPyramid();

    private static final int MAX_LEVELS = 6;

    /** Highest mip level in the pyramid. */
    @Getter
    private int levels = 0;
    private int width = 0;
    private int height = 0;
    private GpuTexture texture;
    /** All levels, sampled by the glass shader with textureLod. */
    @Getter
    private GpuTextureView fullView;
    /** One view per level, each is the source of the next downsample. */
    private GpuTextureView[] levelViews = new GpuTextureView[0];
    /** Same size and mip count as the pyramid, since a copy uses the same mip level on both sides. Level 0 is unused. */
    private GpuTexture scratch;
    /** One view per scratch level, each is the render target of its downsample. */
    private GpuTextureView[] scratchViews = new GpuTextureView[0];

    /** (Re)allocates the pyramid for a w x h framebuffer. Must be called while no render pass is open. */
    public void ensure(int w, int h) {
        if (texture != null && w == width && h == height) return;
        release();

        width = w;
        height = h;
        levels = Math.min(MAX_LEVELS, 31 - Integer.numberOfLeadingZeros(Math.max(1, Math.min(w, h))));

        GpuDevice device = RenderSystem.getDevice();
        texture = device.createTexture(() -> "spell-renderer blur pyramid",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, w, h, 1, levels + 1);
        scratch = device.createTexture(() -> "spell-renderer blur scratch",
                GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, w, h, 1, levels + 1);
        fullView = device.createTextureView(texture, 0, levels + 1);
        levelViews = new GpuTextureView[levels + 1];
        scratchViews = new GpuTextureView[levels + 1];
        for (int i = 0; i <= levels; i++) {
            levelViews[i] = device.createTextureView(texture, i, 1);
            scratchViews[i] = device.createTextureView(scratch, i, 1);
        }
    }

    /** Captures the frame's target into level 0 and builds the pyramid. Must be called while no render pass is open. */
    public void build(SpellFrame frame, FrameUniforms uniforms) {
        CommandEncoder encoder = frame.getEncoder();
        encoder.copyTextureToTexture(frame.getTarget().getColorTexture(), texture, 0, 0, 0, 0, 0, width, height);

        for (int i = 1; i <= levels; i++) {
            int level = i;
            try (RenderPass pass = encoder.createRenderPass(() -> "spell-renderer kawase " + level, RenderPassLayouts.COLOR_ONLY, scratchViews[i])) {
                CompiledRenderPipeline compiled = SpellPipelines.compiled(SpellPipelines.KAWASE_DOWN, pass.activeSubpass());
                if (compiled == null) return; // shaders failed to compile, already logged
                pass.setPipeline(compiled);
                pass.setUniform(SpellPipelines.SOURCE_SAMPLER, levelViews[i - 1], RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setUniform(SpellPipelines.KAWASE_BLOCK, uniforms.kawase()[i]);
                pass.draw(3, 1, 0, 0);
            }
            encoder.copyTextureToTexture(scratch, texture, i, 0, 0, 0, 0, levelSize(width, i), levelSize(height, i));
        }
    }

    public static int levelSize(int size, int level) {
        return Math.max(1, size >> level);
    }

    private void release() {
        for (GpuTextureView view : levelViews) view.close();
        for (GpuTextureView view : scratchViews) view.close();
        levelViews = new GpuTextureView[0];
        scratchViews = new GpuTextureView[0];
        if (fullView != null) {
            fullView.close();
            fullView = null;
        }
        if (texture != null) {
            texture.close();
            texture = null;
        }
        if (scratch != null) {
            scratch.close();
            scratch = null;
        }
        levels = 0;
        width = 0;
        height = 0;
    }

    public void destroy() {
        release();
    }
}
