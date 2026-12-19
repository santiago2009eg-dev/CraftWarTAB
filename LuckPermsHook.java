package com.craftwar.tab;

import net.luckperms.api.LuckPerms;
import net.luckperms.api.event.EventSubscription;
import net.luckperms.api.event.user.UserDataRecalculateEvent;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.NodeType;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Conexión con LuckPerms. Solo se carga si LuckPerms está instalado. */
final class LuckPermsHook {

    private final LuckPerms lp;
    private final EventSubscription<UserDataRecalculateEvent> subscription;

    LuckPermsHook(CraftWarTab plugin) {
        RegisteredServiceProvider<LuckPerms> rsp = Bukkit.getServicesManager().getRegistration(LuckPerms.class);
        if (rsp == null) throw new IllegalStateException("LuckPerms todavía no está disponible");
        lp = rsp.getProvider();
        // Cada vez que cambian los permisos/rango de un jugador, se actualiza su nombre en el TAB.
        subscription = lp.getEventBus().subscribe(plugin, UserDataRecalculateEvent.class, e -> {
            UUID id = e.getUser().getUniqueId();
            Bukkit.getScheduler().runTask(plugin, () -> {
                Player p = Bukkit.getPlayer(id);
                if (p != null) plugin.refresh(p);
            });
        });
    }

    /** Prefijo vigente del jugador (el de su grupo principal según el peso en LuckPerms). */
    String prefix(Player p) {
        User u = lp.getUserManager().getUser(p.getUniqueId());
        if (u == null) return "";
        String prefix = u.getCachedData().getMetaData().getPrefix();
        return prefix == null ? "" : prefix;
    }

    /**
     * Grupos del jugador en LuckPerms, leídos de los nodos de herencia (NUNCA de permisos:
     * un permiso "*" o "group.*" no cuenta como tener todos los grupos, y el weight no se usa).
     *
     *  direct    = los grupos que el jugador tiene asignados directamente (/lp user X parent set|add ...).
     *              Lo que esos grupos hereden de otros grupos NO sube el rango. (Recomendado)
     *  inherited = los directos más todos los que heredan.
     *  primary   = solo el grupo principal guardado en LuckPerms.
     *
     * Solo cuentan los nodos válidos en este servidor (contexto server=... del config de LuckPerms).
     */
    Collection<String> groupNames(Player p, String detection) {
        User u = lp.getUserManager().getUser(p.getUniqueId());
        if (u == null) return List.of();
        if ("primary".equals(detection)) {
            String g = u.getPrimaryGroup();
            return g == null ? List.of() : List.of(g);
        }
        var ctx = lp.getContextManager().getStaticContext();
        List<String> direct = new ArrayList<>();
        for (var n : u.getNodes(NodeType.INHERITANCE)) {
            if (n.getValue() && !n.hasExpired() && n.getContexts().isSatisfiedBy(ctx)) direct.add(n.getGroupName());
        }
        if (direct.isEmpty()) {
            String g = u.getPrimaryGroup();
            if (g != null) direct.add(g);
        }
        if (!"inherited".equals(detection)) return direct;
        return RankSorter.expandInherited(direct, name -> {
            Group g = lp.getGroupManager().getGroup(name);
            List<String> parents = new ArrayList<>();
            if (g != null) {
                for (var n : g.getNodes(NodeType.INHERITANCE)) {
                    if (n.getValue() && !n.hasExpired() && n.getContexts().isSatisfiedBy(ctx)) parents.add(n.getGroupName());
                }
            }
            return parents;
        });
    }

    void close() {
        subscription.close();
    }
}
