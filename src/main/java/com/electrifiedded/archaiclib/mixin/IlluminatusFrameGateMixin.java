package com.electrifiedded.archaiclib.mixin;

import com.electrifiedded.archaiclib.haev.client.shader.NativeUpcall;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.FFIType;
import org.lwjgl.system.libffi.LibFFI;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.invoke.MethodHandles;

/**
 * DLSS of Illuminatus beta 0.2 on RTX 30 cards makes its callbacks in a way that LWJGL 3.4.3 (Cleanroom 0.7.21) no longer has.
 * Makes the same callbacks with Java itself; with older LWJGL Illuminatus does it as before.
 */
@Pseudo
@Mixin(targets = "com.illuminatus.upscale.dlss.FrameGate", remap = false)
public abstract class IlluminatusFrameGateMixin {
    @Inject(method = "upcall", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void archaiclib$upcall(FFIType result, @Coerce Object body, int args, CallbackInfoReturnable<Long> ci) throws ReflectiveOperationException {
        try {
            Class.forName("org.lwjgl.system.Callback$Descriptor").getConstructor(MethodHandles.Lookup.class, FFICIF.class);
        } catch (NoSuchMethodException gone) {
            ci.setReturnValue(NativeUpcall.create(body, Class.forName("com.illuminatus.upscale.dlss.FrameGate$Body"), args, result == LibFFI.ffi_type_pointer));
        }
    }
}
