package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.modern.kinetics.client.RotorBatch;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turning machine parts are drawn together at the end of the tiles of a pass. */
@Mixin(TileEntityRendererDispatcher.class)
public abstract class RotorBatchMixin {
    @Inject(method = "render(Lnet/minecraft/tileentity/TileEntity;FI)V", at = @At("HEAD"), cancellable = true)
    private void archaiclib$tile(TileEntity t, float partial, int stage, CallbackInfo ci) { if (RotorBatch.tile((TileEntityRendererDispatcher) (Object) this, t, partial, stage)) ci.cancel(); }
    @Inject(method = "preDrawBatch", at = @At("HEAD"), remap = false)
    private void archaiclib$begin(CallbackInfo ci) { RotorBatch.begin(); }
    @Inject(method = "drawBatch", at = @At("HEAD"), remap = false)
    private void archaiclib$flush(int pass, CallbackInfo ci) { RotorBatch.flush(); }
}
