package com.ianblk.zianmanager;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Single place that tells online operators (once) and those who join later that a subsystem is blocked. */
public final class OpAlerts {
    private static final Map<String, Component> RAISED = new LinkedHashMap<>();
    private static MinecraftServer server;

    private OpAlerts() {}

    public static synchronized void bind(MinecraftServer value) { server = value; RAISED.clear(); }

    public static synchronized void unbind() { server = null; RAISED.clear(); }

    public static void rewards() { raise("rewards", Component.translatableWithFallback("zianmanager.alert.rewards", "El diario de premios está bloqueado: no se entregarán premios. Revisa el log del servidor.")); }
    public static void vault() { raise("vault", Component.translatableWithFallback("zianmanager.alert.vault", "La política de bóvedas está bloqueada: las aperturas están detenidas. Revisa el log del servidor.")); }
    public static void time() { raise("time", Component.translatableWithFallback("zianmanager.alert.time", "El tiempo de dungeon no se puede guardar o leer: la entrada está bloqueada. Revisa el log del servidor.")); }
    public static void start() { raise("start", Component.translatableWithFallback("zianmanager.alert.start", "Zian Manager no pudo arrancar y está desactivado. Revisa el log del servidor.")); }
    public static void npcJournal() { raise("npc_journal", Component.translatableWithFallback("zianmanager.alert.npc_journal", "El diario de comandos de NPC está lleno: los NPC con comandos no responderán hasta revisarlo. Revisa el log del servidor.")); }
    public static void zoneReward() { raise("zone_reward", Component.translatableWithFallback("zianmanager.alert.zone_reward", "Falló un premio de fin de zona; revisa el log del servidor.")); }

    public static synchronized void raise(String id, Component text) {
        if (server == null || RAISED.size() >= 16 || RAISED.putIfAbsent(id, text) != null) return;
        for (var player : List.copyOf(server.getPlayerList().getPlayers())) if (op(player)) send(player, text);
    }

    public static synchronized void joined(ServerPlayer player) {
        if (server != null && op(player)) RAISED.values().forEach(text -> send(player, text));
    }

    private static boolean op(ServerPlayer player) { return server.getPlayerList().isOp(player.getGameProfile()) || com.ianblk.zianmanager.permission.ManagerPermissions.allows(player.createCommandSourceStack(), "admin", true); }

    private static void send(ServerPlayer player, Component text) {
        player.sendSystemMessage(Messages.format(text.copy().withStyle(ChatFormatting.RED)));
    }
}
