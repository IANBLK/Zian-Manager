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
                return administrative ? withoutWildcard(decision, LuckPermsLookup.lookup(source.getPlayer(), probe("zianmanager." + action))) : decision;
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

    /** A node that cannot exist explicitly; if it resolves TRUE, a wildcard (`*`, `zianmanager.*`) is granting. */
    static String probe(String node) {
        int dot = node.lastIndexOf('.');
        return (dot < 0 ? "" : node.substring(0, dot + 1)) + "zian-wildcard-probe";
    }

    /** A TRUE that a wildcard could also produce does not count for administrative or privileged nodes. */
    static LuckPermsLookup.Decision withoutWildcard(LuckPermsLookup.Decision decision, LuckPermsLookup.Decision probe) {
        return decision == LuckPermsLookup.Decision.TRUE && probe == LuckPermsLookup.Decision.TRUE ? LuckPermsLookup.Decision.UNDEFINED : decision;
    }

    /** Explicit grant only: wildcards never give privileges such as the dungeon time bypass. */
    public static boolean explicitlyGranted(net.minecraft.server.level.ServerPlayer player, String node) {
        try {
            return withoutWildcard(LuckPermsLookup.lookup(player, node), LuckPermsLookup.lookup(player, probe(node))) == LuckPermsLookup.Decision.TRUE;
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
