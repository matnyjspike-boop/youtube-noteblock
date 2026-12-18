package com.example.jukebox.client;

import com.example.jukebox.Payloads;
import com.example.jukebox.YoutubeNoteBlock;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;

public class YoutubeNoteBlockClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        YoutubeNoteBlock.openScreenHook = pos -> Minecraft.getInstance().setScreen(new YtScreen(pos));

        ClientPlayNetworking.registerGlobalReceiver(Payloads.Play.TYPE,
                (p, ctx) -> YtClient.play(p.pos(), p.url(), p.elapsedMs()));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Stop.TYPE,
                (p, ctx) -> YtClient.stop(p.pos()));

        ClientTickEvents.END_CLIENT_TICK.register(YtClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> YtClient.stopAll());
    }
}
