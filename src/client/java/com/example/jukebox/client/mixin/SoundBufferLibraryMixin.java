package com.example.jukebox.client.mixin;

import com.example.jukebox.client.YtSession;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundBufferLibrary.class)
public class SoundBufferLibraryMixin {
    @Inject(method = "getStream", at = @At("HEAD"), cancellable = true)
    private void youtubenoteblock$getStream(ResourceLocation location, boolean looping,
                                            CallbackInfoReturnable<CompletableFuture<AudioStream>> cir) {
        if (YtSession.isOurs(location)) {
            cir.setReturnValue(YtSession.open(location));
        }
    }
}
