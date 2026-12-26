package com.electrifiedded.archaiclib.haev.mixin.mod;

import com.electrifiedded.archaiclib.haev.client.shader.HorrorPass;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hydra Dominatus picks the detail of far terrain by the size of a voxel on the screen; with the Horror shader also by
 * how much of it is left in the haze. Another version of the mod without this field simply stays as it is.
 */
@Pseudo
@Mixin(targets = "com.hydradominatus.voxel.VoxRenderer", remap = false)
public abstract class MixinHydraDetail {
    @ModifyExpressionValue(method = "visit", at = @At(value = "FIELD", target = "Lcom/hydradominatus/voxel/VoxRenderer;detail:F", opcode = Opcodes.GETFIELD),
            require = 0, remap = false)
    private float archaiclib$haze(float detail, int level, int x, int y, int z, double reach) {
        int span = 32 << level;
        return detail * HorrorPass.farCoarseness((double) x * span, (double) y * span, (double) z * span, span);
    }
}
