package dev.nocturne.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.nocturne.Sky;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	@Shadow @Final private RenderTarget renderTarget;

	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void nocturne$render(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo ci) {
		Sky sky = Sky.current();
		if (sky == null) return;
		// The End never sets the rain value, so only read it in the overworld.
		float rain = state.skybox == DimensionType.Skybox.END ? 0 : 1 - state.rainBrightness;
		sky.render(renderTarget, 1 - 0.45F * rain);
		ci.cancel();
	}
}
