package com.electrifiedded.archaiclib.mixin;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.dedicated.DedicatedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.TimeUnit;

/**
 * 1.12 runs RCON commands in the RCON thread, beside the ticking world (ConcurrentModificationException, half-made
 * networks). With -Darchaiclib.rconOnServerThread=true they wait for the server thread, as in 1.13+. For tests.
 */
@Mixin(DedicatedServer.class)
public abstract class RconThreadMixin {
    @Inject(method = "handleRConCommand", at = @At("HEAD"), cancellable = true)
    private void archaiclib$onServerThread(String command, CallbackInfoReturnable<String> cir) {
        MinecraftServer s = (MinecraftServer) (Object) this;
        if (!Boolean.getBoolean("archaiclib.rconOnServerThread") || s.isCallingFromMinecraftThread()) return;
        try {
            cir.setReturnValue(s.callFromMainThread(() -> ((DedicatedServer) (Object) this).handleRConCommand(command)).get(30, TimeUnit.SECONDS));
        } catch (Exception e) {
            cir.setReturnValue("failed: " + e);
        }
    }
}
