package com.ianblk.zianmanager.permission;

import net.minecraft.commands.CommandSourceStack;
import java.util.function.Supplier;

public final class ManagerPermissions {
    private ManagerPermissions() {}

    public static boolean allows(CommandSourceStack source, String action, boolean administrative) {
        if (source.getPlayer() == null) return source.hasPermission(2);
        return evaluate(administrative ? source.hasPermission(2) : true, () -> {
            try {
                var decision = LuckPermsLookup.lookup(source.getPlayer(), "zianmanager." + action);
                return administrative && decision == LuckPermsLookup.Decision.TRUE ? withoutWildcard(decision, LuckPermsLookup.explicitNode(source.getPlayer(), "zianmanager." + action)) : decision;
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(exception);
            }
        });
    }

    /** Guardar comandos de NPC (se ejecutan con nivel 4): exige OP 4 y que LuckPerms no lo deniegue; un TRUE solo no basta. */
    public static boolean allowsNpcCommands(CommandSourceStack source) {
        if (!source.hasPermission(4)) return false;
        if (source.getPlayer() == null) return true;
        try {
            return npcCommandsDecision(true, LuckPermsLookup.lookup(source.getPlayer(), "zianmanager.admin.npc-commands"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /** Lista blanca y recompensas de tipo comando de las misiones: mismo criterio que los comandos de NPC (OP 4 comprobado en el servidor; un TRUE de LuckPerms o un comodín no lo concede, un FALSE lo quita). */
    public static boolean allowsQuestCommands(CommandSourceStack source) {
        if (!source.hasPermission(4)) return false;
        if (source.getPlayer() == null) return true;
        try {
            return questCommandsDecision(true, LuckPermsLookup.lookup(source.getPlayer(), "zianmanager.admin.quest-commands"));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return false;
        }
    }

    static boolean questCommandsDecision(boolean op4, LuckPermsLookup.Decision decision) {
        return npcCommandsDecision(op4, decision);
    }

    /** A TRUE that comes only from a wildcard (`*`, `zianmanager.*`) does not count for administrative or privileged nodes; an explicit FALSE is untouched. */
    static LuckPermsLookup.Decision withoutWildcard(LuckPermsLookup.Decision decision, boolean exactNodeGranted) {
        return decision == LuckPermsLookup.Decision.TRUE && !exactNodeGranted ? LuckPermsLookup.Decision.UNDEFINED : decision;
    }

    /** Explicit grant only: wildcards never give privileges such as the dungeon time bypass. */
    public static boolean explicitlyGranted(net.minecraft.server.level.ServerPlayer player, String node) {
        try {
            var decision = LuckPermsLookup.lookup(player, node);
            return decision == LuckPermsLookup.Decision.TRUE && LuckPermsLookup.explicitNode(player, node);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            return false;
        }
    }

    static boolean npcCommandsDecision(boolean op4, LuckPermsLookup.Decision decision) {
        return op4 && decision != LuckPermsLookup.Decision.FALSE;
    }

    static boolean evaluate(boolean fallback, Supplier<LuckPermsLookup.Decision> lookup) {
        try {
            return switch (lookup.get()) {
                case TRUE -> true;
                case FALSE -> false;
                case ABSENT, UNDEFINED -> fallback;
            };
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }
}
