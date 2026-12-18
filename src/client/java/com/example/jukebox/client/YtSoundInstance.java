package com.example.jukebox.client;

import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.valueproviders.ConstantFloat;

public class YtSoundInstance extends AbstractSoundInstance {
    public static final int RANGE = 48; // блоков до полного затухания

    private final Sound customSound;

    public YtSoundInstance(ResourceLocation id, BlockPos pos) {
        super(id, SoundSource.RECORDS, SoundInstance.createUnseededRandom());
        this.x = pos.getX() + 0.5;
        this.y = pos.getY() + 0.5;
        this.z = pos.getZ() + 0.5;
        this.volume = 1.0F;
        this.pitch = 1.0F;
        this.looping = false;
        this.delay = 0;
        this.relative = false;
        this.attenuation = SoundInstance.Attenuation.LINEAR;
        // stream = true: движок возьмёт поток через getStream() (подменяется в миксине)
        this.customSound = new Sound(id, ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1,
                Sound.Type.FILE, true, false, RANGE);
    }

    /** Обходим sounds.json: сообщаем движку готовый Sound. */
    @Override
    public WeighedSoundEvents resolve(SoundManager soundManager) {
        this.sound = this.customSound;
        return new WeighedSoundEvents(this.location, null);
    }
}
