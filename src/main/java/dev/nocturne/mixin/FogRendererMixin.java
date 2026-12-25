package dev.nocturne.mixin;

import dev.nocturne.Sky;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
	/** Far blocks fade into the custom sky. Water, lava, Blindness and Darkness keep their normal fog. */
	@Inject(method = "computeFogColor", at = @At("TAIL"))
	private void nocturne$fogColor(Camera camera, float partialTicks, ClientLevel level, int renderDistance, float darken, Vector4f dest, CallbackInfo ci) {
		Sky sky = Sky.current();
		if (sky == null || camera.getFluidInCamera() != FogType.NONE || level.dimensionType().skybox() == DimensionType.Skybox.NONE) return;
		if (camera.entity() instanceof LivingEntity e && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS))) return;
		float light = 1 - 0.45F * level.getRainLevel(partialTicks);
		dest.set((sky.fog >> 16 & 255) / 255F * light, (sky.fog >> 8 & 255) / 255F * light, (sky.fog & 255) / 255F * light, 1);
	}
}
