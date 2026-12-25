package dev.nocturne;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.joml.Vector4f;

import java.util.Optional;
import java.util.OptionalDouble;

/** The order matches the SKY numbers in sky.fsh. fog is the colour far away blocks fade into. */
public enum Sky {
	SATURN("Saturn", 0x0B0A16), AURORA("Aurora", 0x0A2A28), GALAXY("Galaxy", 0x120E22), NEBULA("Nebula", 0x1E0B36),
	METEORS("Meteors", 0x1A1236), STAR_TRAILS("Star Trails", 0x0D172B), COMET("Comet", 0x081A2E), HYPERSPACE("Hyperspace", 0x040716),
	SUNSET("Sunset", 0xF79A5E), GOLDEN("Golden Sunset", 0xFBBE6A), PINK("Pink Sky", 0xFBC8DA), CRIMSON("Crimson", 0x2A0610),
	BLACK_HOLE("Black Hole", 0x0A060C), SYNTHWAVE("Synthwave", 0xD9367F), SAKURA("Sakura", 0xFCD9DC), BLOOD_MOON("Blood Moon", 0x3A080A),
	BLUE_DAY("Clear Day", 0xB8DDFF), STORM("Storm", 0x283239), ECLIPSE("Eclipse", 0x2F1D19), DEEP_SPACE("Deep Blue", 0x05182A);

	public final String label;
	public final int fog;
	public final RenderPipeline world, preview;

	Sky(String label, int fog) {
		this.label = label;
		this.fog = fog;
		String name = name().toLowerCase(java.util.Locale.ROOT);
		this.world = RenderPipelines.register(base("sky_" + name).withVertexShader(Nocturne.id("core/sky"))
			.withColorTargetState(ColorTargetState.DEFAULT)
			.withVertexBinding(0, DefaultVertexFormat.POSITION).build());
		this.preview = RenderPipelines.register(base("sky_preview_" + name).withVertexShader(Nocturne.id("core/sky_preview"))
			.withShaderDefine("PREVIEW")
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR).build());
	}

	private RenderPipeline.Builder base(String name) {
		return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
			.withLocation(Nocturne.id("pipeline/" + name))
			.withBindGroupLayout(BindGroupLayouts.PROJECTION)
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withFragmentShader(Nocturne.id("core/sky"))
			.withShaderDefine("SKY", ordinal())
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withCull(false);
	}

	/** The chosen sky, or null when custom skies are off. */
	public static Sky current() {
		if (!Config.INSTANCE.skyOn) return null;
		for (Sky s : values()) if (s.label.equals(Config.INSTANCE.sky)) return s;
		return NEBULA;
	}

	private static GpuBuffer cube;

	public void render(RenderTarget target, float brightness) {
		if (cube == null) cube = buildCube();
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		GpuBuffer indexBuffer = indices.getBuffer(36);
		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
			.writeTransform(RenderSystem.getModelViewMatrixCopy(), new Vector4f(brightness, brightness, brightness, 1));
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Nocturne sky",
			target.getColorTextureView(), Optional.empty(), target.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(world));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setVertexBuffer(0, cube.slice());
			pass.setIndexBuffer(indexBuffer, indices.type());
			pass.drawIndexed(36, 1, 0, 0, 0);
		}
	}

	private static GpuBuffer buildCube() {
		int[][] faces = {{0, 1, 3, 2}, {4, 5, 7, 6}, {0, 1, 5, 4}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 3, 7, 5}};
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(24 * DefaultVertexFormat.POSITION.getVertexSize())) {
			BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
			for (int[] face : faces) {
				for (int c : face) builder.addVertex((c & 1) == 0 ? -100 : 100, (c & 2) == 0 ? -100 : 100, (c & 4) == 0 ? -100 : 100);
			}
			try (MeshData mesh = builder.buildOrThrow()) {
				return RenderSystem.getDevice().createBuffer(() -> "Nocturne sky cube", GpuBuffer.USAGE_VERTEX, mesh.vertexBuffer());
			}
		}
	}
}
