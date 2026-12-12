package com.chaos.wolf.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.WolfEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {

    @Inject(method = "setupTransforms", at = @At("TAIL"))
    private void chaoswolf$transforms(LivingEntityRenderState state, MatrixStack matrices, float bodyYaw, float baseHeight, CallbackInfo ci) {
        if (state instanceof WolfEntityRenderState wolf) {
            if (wolf.angerTime && !wolf.baby) {
                float pull = (float) Math.sin(state.age * 0.16f) * 6f;
                matrices.translate(0.0, 0.15, 0.35);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(74f + pull));
                matrices.translate(0.0, -0.15, -0.35);
            }
        } else if (state.shaking) {
            matrices.translate(state.height / 2.0, 0.55, 0.0);
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(90f));
        }
    }
}
