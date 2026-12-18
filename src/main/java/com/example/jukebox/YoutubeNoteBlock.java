package com.example.jukebox;

import java.util.function.Consumer;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Blocks;

public class YoutubeNoteBlock implements ModInitializer {
    public static final String MOD_ID = "youtubenoteblock";

    /** Клиент подставляет сюда открытие экрана. На сервере остаётся пустышкой. */
    public static volatile Consumer<BlockPos> openScreenHook = pos -> {};

    @Override
    public void onInitialize() {
        Payloads.registerAll();

        ServerPlayNetworking.registerGlobalReceiver(Payloads.PlayRequest.TYPE,
                (p, ctx) -> ServerTracks.play(ctx.player(), p.pos(), p.url()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.StopRequest.TYPE,
                (p, ctx) -> ServerTracks.stop(ctx.player(), p.pos()));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Finished.TYPE,
                (p, ctx) -> ServerTracks.finished(ctx.player(), p.pos(), p.url()));

        // Shift + ПКМ пустыми руками по нотному блоку -> GUI. Обычный ПКМ меняет ноту как раньше.
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
            if (!player.isShiftKeyDown()) return InteractionResult.PASS;
            if (!player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) return InteractionResult.PASS;
            if (!level.getBlockState(hit.getBlockPos()).is(Blocks.NOTE_BLOCK)) return InteractionResult.PASS;
            if (level.isClientSide) openScreenHook.accept(hit.getBlockPos());
            return InteractionResult.SUCCESS;
        });

        // Мгновенная остановка, когда блок сломал игрок. Остальное (взрывы, поршни) ловит tick().
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
            if (level instanceof ServerLevel sl && state.is(Blocks.NOTE_BLOCK)) ServerTracks.stopAt(sl, pos);
        });

        ServerTickEvents.END_SERVER_TICK.register(ServerTracks::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ServerTracks.forget(handler.getPlayer().getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ServerTracks.clear());
    }
}
