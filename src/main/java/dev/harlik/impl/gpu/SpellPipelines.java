package dev.harlik.impl.gpu;

import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.UniformType;
import dev.harlik.SpellRenderer;
import dev.harlik.impl.buffer.VertexFormat;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;

/**
 * Every render pipeline spell-renderer draws with. A pipeline bundles the shaders with the fixed state
 * (blend, cull, depth, vertex layout, bindings), so the same description works on the OpenGL and the Vulkan backend.
 * Shader sources live in {@code assets/spell-renderer/shaders/core/}.
 */
public final class SpellPipelines {

    /** Uniform block holding the orthographic projection, see {@code rectangle.vsh}. */
    public static final String PROJECTION_BLOCK = "SpellProjection";
    /** Uniform block with the glass constants, see {@code glass.fsh}. */
    public static final String GLASS_BLOCK = "SpellGlass";
    /** Uniform block with the source texel size of one Kawase downsample, see {@code kawase_down.fsh}. */
    public static final String KAWASE_BLOCK = "SpellKawase";

    public static final String TEXTURE_SAMPLER = "uTexture";
    public static final String ATLAS_SAMPLER = "uAtlas";
    public static final String BACKGROUND_SAMPLER = "uBackground";
    public static final String SOURCE_SAMPLER = "uSource";

    private static final BindGroupLayout PROJECTION_LAYOUT = BindGroupLayout.builder()
            .withUniform(PROJECTION_BLOCK, UniformType.UNIFORM_BUFFER)
            .build();
    private static final BindGroupLayout TEXTURE_LAYOUT = BindGroupLayout.builder()
            .withUniform(TEXTURE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout ATLAS_LAYOUT = BindGroupLayout.builder()
            .withUniform(ATLAS_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
            .build();
    private static final BindGroupLayout GLASS_LAYOUT = BindGroupLayout.builder()
            .withUniform(BACKGROUND_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(GLASS_BLOCK, UniformType.UNIFORM_BUFFER)
            .build();
    private static final BindGroupLayout KAWASE_LAYOUT = BindGroupLayout.builder()
            .withUniform(SOURCE_SAMPLER, UniformType.COMBINED_IMAGE_SAMPLER)
            .withUniform(KAWASE_BLOCK, UniformType.UNIFORM_BUFFER)
            .build();

    /** glBlendFunc(SRC_ALPHA, ONE_MINUS_SRC_ALPHA) for color and alpha alike. BlendFunction.TRANSLUCENT blends alpha differently. */
    private static final BlendFunction ALPHA_BLEND = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA);

    private static final RenderPipeline.Snippet SHAPE = RenderPipeline.builder()
            .withBindGroupLayout(PROJECTION_LAYOUT)
            .withColorTargetState(new ColorTargetState(ALPHA_BLEND))
            .withDepthStencilState(Optional.empty())
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .buildSnippet();

    public static final RenderPipeline RECTANGLE = RenderPipeline.builder(SHAPE)
            .withLocation(id("pipeline/rectangle"))
            .withVertexShader(id("core/rectangle"))
            .withFragmentShader(id("core/rectangle"))
            .withVertexBinding(0, VertexFormat.RECTANGLE.gpu())
            .build();

    public static final RenderPipeline IMAGE = RenderPipeline.builder(SHAPE)
            .withLocation(id("pipeline/image"))
            .withVertexShader(id("core/rectangle"))
            .withFragmentShader(id("core/image"))
            .withBindGroupLayout(TEXTURE_LAYOUT)
            .withVertexBinding(0, VertexFormat.RECTANGLE.gpu())
            .build();

    public static final RenderPipeline TEXT = RenderPipeline.builder(SHAPE)
            .withLocation(id("pipeline/text"))
            .withVertexShader(id("core/text"))
            .withFragmentShader(id("core/text"))
            .withBindGroupLayout(ATLAS_LAYOUT)
            .withVertexBinding(0, VertexFormat.TEXT.gpu())
            .build();

    public static final RenderPipeline GLASS = RenderPipeline.builder(SHAPE)
            .withLocation(id("pipeline/glass"))
            .withVertexShader(id("core/glass"))
            .withFragmentShader(id("core/glass"))
            .withBindGroupLayout(GLASS_LAYOUT)
            .withVertexBinding(0, VertexFormat.GLASS.gpu())
            .build();

    /** Fullscreen triangle from gl_VertexID, no vertex buffer and no blending. */
    public static final RenderPipeline KAWASE_DOWN = RenderPipeline.builder()
            .withLocation(id("pipeline/kawase_down"))
            .withVertexShader(id("core/blur"))
            .withFragmentShader(id("core/kawase_down"))
            .withBindGroupLayout(KAWASE_LAYOUT)
            .withColorTargetState(new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL))
            .withDepthStencilState(Optional.empty())
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .build();

    private static final List<RenderPipeline> ALL = List.of(RECTANGLE, IMAGE, TEXT, GLASS, KAWASE_DOWN);

    /**
     * Our own cache instead of Minecraft's: its fallback cache only sees the vanilla pack and its main cache
     * is only installed once the first resource reload finishes, so our shaders would be missing until then.
     */
    private static PipelineCache cache;
    /** Pipelines that failed to compile, so the error is logged once instead of every frame. */
    private static final Set<PipelineCache.Key> failed = new HashSet<>();

    private SpellPipelines() {}

    /** Returns the pipeline compiled for the subpass of an open render pass, or null if its shaders failed to compile. */
    public static CompiledRenderPipeline compiled(RenderPipeline pipeline, RenderPassLayout.Subpass subpass) {
        var key = new PipelineCache.Key(pipeline, subpass);
        if (failed.contains(key)) return null;

        if (cache == null) cache = new PipelineCache(RenderSystem.getPipelineBuilder(), new ResourceShaderSource());
        CompiledRenderPipeline compiled = cache.get(key);
        if (compiled == null) {
            failed.add(key);
            SpellRenderer.LOGGER.error("Failed to compile pipeline {}", pipeline.getLocation());
        }
        return compiled;
    }

    /** Compiles every pipeline up front so shader errors show up in the log at startup instead of on first draw. */
    public static void precompileAll() {
        for (RenderPipeline pipeline : ALL) {
            compiled(pipeline, RenderPassLayouts.COLOR_ONLY.subpass(0));
        }
    }

    /** Reads shader sources straight from the resource manager. None of our shaders use includes. */
    private static final class ResourceShaderSource implements ShaderSource {

        @Override
        public String getShader(Identifier location, ShaderType type) {
            Identifier file = new FileToIdConverter("shaders", type.getExtension()).idToFile(location);
            Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(file);
            if (resource.isEmpty()) {
                SpellRenderer.LOGGER.error("Missing shader {}", file);
                return null;
            }
            try (var stream = resource.get().open()) {
                return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                SpellRenderer.LOGGER.error("Failed to read shader {}: {}", file, e.toString());
                return null;
            }
        }

        @Override
        public CachedIncludeSource getInclude(Identifier location) {
            return null;
        }

        @Override
        public void close() {}
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(SpellRenderer.MOD_ID, path);
    }
}
