package com.example.jukebox;

import java.util.*;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

public final class ServerTracks {
    private ServerTracks() {}

    private static final double ENTER = 56, LEAVE = 80; // гистерезис, чтобы не дёргать клиентов на границе
    private static final Pattern YT = Pattern.compile(
            "^https?://(www\\.|m\\.|music\\.)?(youtube\\.com|youtu\\.be)/\\S+$", Pattern.CASE_INSENSITIVE);

    private static final Map<GlobalPos, Track> TRACKS = new HashMap<>();
    private static final Map<UUID, Long> COOLDOWN = new HashMap<>();
    private static int ticks;

    private static final class Track {
        final String url;
        final long startMs = System.currentTimeMillis();
        final Set<UUID> informed = new HashSet<>();
        Track(String url) { this.url = url; }
    }

    private static boolean reachable(ServerPlayer p, ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.NOTE_BLOCK) && p.distanceToSqr(Vec3.atCenterOf(pos)) <= 100;
    }

    public static void play(ServerPlayer player, BlockPos pos, String rawUrl) {
        ServerLevel level = player.serverLevel();
        if (!reachable(player, level, pos)) return;
        String url = rawUrl.trim();
        // Сервер рассылает клиентам только проверенные ссылки на YouTube (защита от SSRF через клиентов).
        if (!YT.matcher(url).matches()) {
            player.displayClientMessage(Component.literal("Нужна ссылка на YouTube"), true);
            return;
        }
        long now = System.currentTimeMillis();
        Long last = COOLDOWN.put(player.getUUID(), now);
        if (last != null && now - last < 1500) return;

        GlobalPos key = GlobalPos.of(level.dimension(), pos.immutable());
        Track old = TRACKS.remove(key);
        if (old != null) notifyStop(level.getServer(), key, old); // старый трек обрывается
        Track t = new Track(url);
        TRACKS.put(key, t);
        sync(level.getServer(), key, t);
    }

    public static void stop(ServerPlayer player, BlockPos pos) {
        ServerLevel level = player.serverLevel();
        if (!reachable(player, level, pos)) return;
        stopAt(level, pos);
    }

    public static void stopAt(ServerLevel level, BlockPos pos) {
        GlobalPos key = GlobalPos.of(level.dimension(), pos.immutable());
        Track t = TRACKS.remove(key);
        if (t != null) notifyStop(level.getServer(), key, t);
    }

    /** Клиент сообщает, что трек доигран: убираем его, чтобы новые игроки не качали зря. */
    public static void finished(ServerPlayer player, BlockPos pos, String url) {
        GlobalPos key = GlobalPos.of(player.serverLevel().dimension(), pos.immutable());
        Track t = TRACKS.get(key);
        if (t == null || !t.url.equals(url) || !t.informed.contains(player.getUUID())) return;
        if (System.currentTimeMillis() - t.startMs < 5000) return;
        TRACKS.remove(key);
        notifyStop(player.server, key, t);
    }

    private static void notifyStop(MinecraftServer server, GlobalPos key, Track t) {
        for (UUID id : t.informed) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) ServerPlayNetworking.send(p, new Payloads.Stop(key.pos()));
        }
        t.informed.clear();
    }

    /** Рассылка Play игрокам, вошедшим в радиус, и Stop тем, кто вышел. */
    private static void sync(MinecraftServer server, GlobalPos key, Track t) {
        Vec3 c = Vec3.atCenterOf(key.pos());
        long elapsed = System.currentTimeMillis() - t.startMs;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean sameDim = p.level().dimension().equals(key.dimension());
            double d2 = sameDim ? p.position().distanceToSqr(c) : Double.MAX_VALUE;
            boolean known = t.informed.contains(p.getUUID());
            if (!known && d2 <= ENTER * ENTER) {
                t.informed.add(p.getUUID());
                ServerPlayNetworking.send(p, new Payloads.Play(key.pos(), t.url, elapsed));
            } else if (known && d2 > LEAVE * LEAVE) {
                t.informed.remove(p.getUUID());
                ServerPlayNetworking.send(p, new Payloads.Stop(key.pos()));
            }
        }
    }

    public static void tick(MinecraftServer server) {
        if (TRACKS.isEmpty() || ++ticks % 10 != 0) return;
        boolean doSync = ticks % 40 == 0;
        for (Iterator<Map.Entry<GlobalPos, Track>> it = TRACKS.entrySet().iterator(); it.hasNext();) {
            Map.Entry<GlobalPos, Track> e = it.next();
            GlobalPos key = e.getKey();
            Track t = e.getValue();
            ServerLevel level = server.getLevel(key.dimension());
            if (level == null) { it.remove(); continue; }
            if (level.isLoaded(key.pos()) && !level.getBlockState(key.pos()).is(Blocks.NOTE_BLOCK)) {
                it.remove();
                notifyStop(server, key, t); // блок исчез (взрыв, поршень, команда)
                continue;
            }
            if (doSync) sync(server, key, t);
        }
    }

    public static void forget(UUID id) {
        COOLDOWN.remove(id);
        for (Track t : TRACKS.values()) t.informed.remove(id);
    }

    public static void clear() { TRACKS.clear(); COOLDOWN.clear(); ticks = 0; }
}
