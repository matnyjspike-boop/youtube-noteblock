package com.example.jukebox;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public final class Payloads {
    private Payloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> id(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(YoutubeNoteBlock.MOD_ID, path));
    }

    // C2S: игрок нажал «Воспроизвести»
    public record PlayRequest(BlockPos pos, String url) implements CustomPacketPayload {
        public static final Type<PlayRequest> TYPE = id("play_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, PlayRequest> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, PlayRequest::pos,
                ByteBufCodecs.stringUtf8(300), PlayRequest::url,
                PlayRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // C2S: «Остановить»
    public record StopRequest(BlockPos pos) implements CustomPacketPayload {
        public static final Type<StopRequest> TYPE = id("stop_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, StopRequest> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, StopRequest::pos,
                StopRequest::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // C2S: клиент дослушал трек до конца
    public record Finished(BlockPos pos, String url) implements CustomPacketPayload {
        public static final Type<Finished> TYPE = id("finished");
        public static final StreamCodec<RegistryFriendlyByteBuf, Finished> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Finished::pos,
                ByteBufCodecs.stringUtf8(300), Finished::url,
                Finished::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // S2C: начать играть (elapsedMs: сколько трек уже идёт)
    public record Play(BlockPos pos, String url, long elapsedMs) implements CustomPacketPayload {
        public static final Type<Play> TYPE = id("play");
        public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Play::pos,
                ByteBufCodecs.stringUtf8(300), Play::url,
                ByteBufCodecs.VAR_LONG, Play::elapsedMs,
                Play::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // S2C: остановить
    public record Stop(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Stop> TYPE = id("stop");
        public static final StreamCodec<RegistryFriendlyByteBuf, Stop> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Stop::pos,
                Stop::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void registerAll() {
        PayloadTypeRegistry.playC2S().register(PlayRequest.TYPE, PlayRequest.CODEC);
        PayloadTypeRegistry.playC2S().register(StopRequest.TYPE, StopRequest.CODEC);
        PayloadTypeRegistry.playC2S().register(Finished.TYPE, Finished.CODEC);
        PayloadTypeRegistry.playS2C().register(Play.TYPE, Play.CODEC);
        PayloadTypeRegistry.playS2C().register(Stop.TYPE, Stop.CODEC);
    }
}
