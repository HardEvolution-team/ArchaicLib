package com.electrifiedded.archaiclib.mixin.flux;

import com.electrifiedded.archaiclib.flux.core.LegacyItemData;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The one place every saved stack passes through on load. */
@Mixin(ItemStack.class)
public abstract class ItemStackMixin {
    @Shadow private NBTTagCompound stackTagCompound;

    @Shadow public abstract Item getItem();

    @Inject(method = "<init>(Lnet/minecraft/nbt/NBTTagCompound;)V", at = @At("RETURN"))
    private void uf$migrate(NBTTagCompound saved, CallbackInfo ci) {
        if (stackTagCompound != null) LegacyItemData.migrate(stackTagCompound, getItem());
    }
}
