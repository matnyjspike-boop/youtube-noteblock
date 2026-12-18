package com.example.jukebox.client;

import com.example.jukebox.Payloads;
import com.example.jukebox.YoutubeNoteBlock;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class YtClient {
    private YtClient() {}

    private static final Map<BlockPos, Active> ACTIVE = new HashMap<>();
    private static int counter;

    private static final class Active {
        final BlockPos pos; final String url; final YtSession session; final YtSoundInstance sound; final Vec3 center;
        boolean started; long startedNs;
        Active(BlockPos pos, String url, YtSession session, YtSoundInstance sound) {
            this.pos = pos; this.url = url; this.session = session; this.sound = sound; this.center = Vec3.atCenterOf(pos);
        }
        void close(SoundManager sm) { sm.stop(sound); session.close(); }
    }

    public static void play(BlockPos pos, String url, long elapsedMs) {
        stop(pos);
        String id = "yt_" + (counter++);
        YtSession session = YtSession.create(id, url, elapsedMs);
        YtSoundInstance sound = new YtSoundInstance(ResourceLocation.fromNamespaceAndPath(YoutubeNoteBlock.MOD_ID, id), pos);
        ACTIVE.put(pos.immutable(), new Active(pos.immutable(), url, session, sound));
    }

    public static void stop(BlockPos pos) {
        Active a = ACTIVE.remove(pos);
        if (a != null) a.close(Minecraft.getInstance().getSoundManager());
    }

    public static void stopAll() {
        SoundManager sm = Minecraft.getInstance().getSoundManager();
        for (Active a : ACTIVE.values()) a.close(sm);
        ACTIVE.clear();
    }

    public static Component status(BlockPos pos) {
        Active a = ACTIVE.get(pos);
        if (a == null) return Component.literal("Не играет");
        YtSession s = a.session;
        if (s.failed) return Component.literal("Ошибка: " + s.error);
        if (!s.ready) return Component.literal("Загрузка...");
        return Component.literal("Играет: " + s.title);
    }

    public static void tick(Minecraft mc) {
        if (ACTIVE.isEmpty()) return;
        if (mc.player == null || mc.level == null) { stopAll(); return; }
        SoundManager sm = mc.getSoundManager();
        Vec3 me = mc.player.position();
        long now = System.nanoTime();

        for (Iterator<Active> it = ACTIVE.values().iterator(); it.hasNext();) {
            Active a = it.next();
            YtSession s = a.session;
            if (s.failed) continue; // остаётся в карте, чтобы GUI показал ошибку

            if (!a.started) {
                // Стартуем звук, когда поток готов и игрок ближе радиуса затухания (48).
                if (s.ready && me.distanceToSqr(a.center) < 40 * 40) {
                    sm.play(a.sound);
                    a.started = true;
                    a.startedNs = now;
                }
                continue;
            }
            if (s.playedToEnd) {
                ClientPlayNetworking.send(new Payloads.Finished(a.pos, a.url));
                a.close(sm);
                it.remove();
                continue;
            }
            if (now - a.startedNs > 3_000_000_000L && !sm.isActive(a.sound)) {
                if (!s.streamOpened) a.started = false; // движок отклонил запуск, пробуем снова
                else { a.close(sm); it.remove(); }       // поток оборвался
            }
        }
    }
}
