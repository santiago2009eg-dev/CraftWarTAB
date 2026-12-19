package com.craftwar.tab;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class CraftWarTab extends JavaPlugin implements Listener {

    private final MiniMessage mm = MiniMessage.miniMessage();
    private List<String> header = List.of();
    private List<String> footer = List.of();
    private BukkitTask task;

    // --- formato de nombres (LuckPerms) ---
    private static final LegacyComponentSerializer LEGACY =
            LegacyComponentSerializer.builder().character('&').hexColors().build();
    private boolean nameEnabled = true;
    private String nameFormat = "%luckperms_prefix%{player}";
    private boolean resetAfterPrefix = true;
    private LuckPermsHook luckPerms;
    private final Map<UUID, Component> lastNames = new HashMap<>();

    // --- orden de la lista TAB (equipos del scoreboard) ---
    private boolean sortEnabled = true;
    private String groupDetection = "direct";
    private boolean overrideForeignTeams = false;
    private RankSorter sorter = new RankSorter(Map.of(), 0);

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
        load();
        if (getServer().getPluginManager().getPlugin("LuckPerms") != null) {
            try {
                luckPerms = new LuckPermsHook(this);
                getLogger().info("LuckPerms detectado: los prefijos se muestran en el TAB.");
            } catch (Throwable t) {
                getLogger().warning("No se pudo conectar con LuckPerms: " + t.getMessage());
            }
        } else {
            getLogger().info("LuckPerms no está instalado: los nombres se muestran sin prefijo.");
        }
    }

    @Override
    public void onDisable() {
        if (task != null) task.cancel();
        if (luckPerms != null) luckPerms.close();
        clearTeams();
        lastNames.clear();
        for (Player p : Bukkit.getOnlinePlayers()) p.playerListName(null);
        for (Player p : Bukkit.getOnlinePlayers()) {
            p.sendPlayerListHeaderAndFooter(Component.empty(), Component.empty());
        }
    }

    private void load() {
        reloadConfig();
        header = getConfig().getStringList("header");
        footer = getConfig().getStringList("footer");
        nameEnabled = getConfig().getBoolean("player-format.enabled", true);
        nameFormat = getConfig().getString("player-format.format", "%luckperms_prefix%{player}");
        resetAfterPrefix = getConfig().getBoolean("player-format.reset-after-prefix", true);
        if (!nameEnabled) {
            lastNames.clear();
            for (Player p : Bukkit.getOnlinePlayers()) p.playerListName(null);
        }
        loadSorting();
        long ticks = Math.max(10, getConfig().getInt("update-ticks", 20));
        if (task != null) task.cancel();
        task = Bukkit.getScheduler().runTaskTimer(this, this::updateAll, 1L, ticks);
    }

    private void updateAll() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            update(p);
            updateName(p);
        }
        syncTeams();
    }

    /** Un cambio de rango en LuckPerms: actualiza el nombre y el orden. */
    void refresh(Player p) {
        updateName(p);
        syncTeams();
    }

    // ------------------------------------------------------------------
    //  Orden de la lista TAB
    //  El cliente ordena la lista por el nombre del equipo del scoreboard y luego por el nombre
    //  del jugador. Cada jugador se mete en un equipo "cwtNNNNN" según su rango en LuckPerms.
    // ------------------------------------------------------------------

    private void loadSorting() {
        sortEnabled = getConfig().getBoolean("player-sorting.enabled", true);
        String mode = getConfig().getString("player-sorting.mode", "luckperms");
        if (!"luckperms".equalsIgnoreCase(mode)) {
            getLogger().warning("player-sorting.mode '" + mode + "' no existe; se usa 'luckperms'.");
        }
        String same = getConfig().getString("player-sorting.same-rank-sort", "alphabetical");
        if (!"alphabetical".equalsIgnoreCase(same)) {
            getLogger().warning("player-sorting.same-rank-sort '" + same + "' no existe; se usa 'alphabetical'.");
        }
        String det = getConfig().getString("player-sorting.group-detection", "direct").toLowerCase(java.util.Locale.ROOT);
        if (det.equals("primary") || det.equals("inherited")) {
            groupDetection = det;
        } else {
            if (det.equals("highest")) {
                getLogger().warning("player-sorting.group-detection 'highest' ya no existe; se usa 'direct'.");
            }
            groupDetection = "direct";
        }
        overrideForeignTeams = getConfig().getBoolean("player-sorting.override-foreign-teams", false);

        Map<String, Integer> priorities = new HashMap<>();
        ConfigurationSection groups = getConfig().getConfigurationSection("player-sorting.groups");
        if (groups != null) {
            for (String key : groups.getKeys(false)) priorities.put(key, groups.getInt(key));
        }
        sorter = new RankSorter(priorities, getConfig().getInt("player-sorting.unknown-groups-priority", 0));
        if (!sortEnabled) clearTeams();
    }

    private Set<Scoreboard> boards() {
        Set<Scoreboard> set = Collections.newSetFromMap(new IdentityHashMap<>());
        if (Bukkit.getScoreboardManager() != null) set.add(Bukkit.getScoreboardManager().getMainScoreboard());
        for (Player p : Bukkit.getOnlinePlayers()) set.add(p.getScoreboard());
        return set;
    }

    private String wantedTeam(Player p) {
        int priority = sorter.highestPriority(luckPerms.groupNames(p, groupDetection));
        return RankSorter.teamName(priority);
    }

    /** Solo toca lo que cambió, así que la lista no parpadea ni se mueve sin motivo. */
    private void syncTeams() {
        if (!sortEnabled || luckPerms == null) return;
        Map<Player, String> wanted = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers()) wanted.put(p, wantedTeam(p));
        for (Scoreboard sb : boards()) {
            for (Map.Entry<Player, String> e : wanted.entrySet()) assign(sb, e.getKey(), e.getValue());
            for (Team t : new ArrayList<>(sb.getTeams())) {
                if (RankSorter.isOurs(t.getName()) && t.getEntries().isEmpty()) t.unregister();
            }
        }
    }

    private void assign(Scoreboard sb, Player p, String teamName) {
        String entry = p.getName();
        Team current = sb.getEntryTeam(entry);
        if (current != null) {
            if (current.getName().equals(teamName)) return; // ya está bien
            if (!RankSorter.isOurs(current.getName()) && !overrideForeignTeams) return; // equipo de otro plugin
        }
        Team team = sb.getTeam(teamName);
        if (team == null) {
            team = sb.registerNewTeam(teamName);
            team.setCanSeeFriendlyInvisibles(false); // igual que no tener equipo: sin efectos visibles
        }
        team.addEntry(entry);
    }

    private void clearTeams() {
        for (Scoreboard sb : boards()) {
            for (Team t : new ArrayList<>(sb.getTeams())) {
                if (RankSorter.isOurs(t.getName())) t.unregister();
            }
        }
    }

    /** Pone en la lista TAB el nombre con el prefijo de LuckPerms según player-format. */
    void updateName(Player p) {
        if (!nameEnabled) return;
        String prefix = luckPerms != null ? prefixToMini(luckPerms.prefix(p)) : "";
        String text = nameFormat
                .replace("%luckperms_prefix%", prefix)
                .replace("{prefix}", prefix)
                .replace("{player}", mm.escapeTags(p.getName()))
                .replace("{ping}", String.valueOf(p.getPing()))
                .replace("{online}", String.valueOf(Bukkit.getOnlinePlayers().size()));
        Component name = mm.deserialize(text);
        // Solo se reenvía si cambió, para no mandar paquetes ni mover la lista cada segundo.
        if (!name.equals(lastNames.put(p.getUniqueId(), name))) p.playerListName(name);
    }

    /** Convierte el prefijo de LuckPerms (&c, &#RRGGBB o MiniMessage) a MiniMessage. */
    private String prefixToMini(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.replace('§', '&');
        if (!(s.contains("<") && s.contains(">"))) { // formato clásico con &
            s = mm.serialize(LEGACY.deserialize(s));
        }
        return resetAfterPrefix ? s + "<reset>" : s;
    }

    private void update(Player p) {
        p.sendPlayerListHeaderAndFooter(build(header, p), build(footer, p));
    }

    private Component build(List<String> lines, Player p) {
        String text = String.join("\n", lines)
                .replace("{online}", String.valueOf(Bukkit.getOnlinePlayers().size()))
                .replace("{ping}", String.valueOf(p.getPing()))
                .replace("{player}", p.getName());
        return mm.deserialize(text);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        updateName(e.getPlayer());
        syncTeams(); // el jugador entra ya en su posición
        Bukkit.getScheduler().runTask(this, this::updateAll); // actualiza a todos: cambia el nº de conectados
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        String entry = e.getPlayer().getName();
        lastNames.remove(e.getPlayer().getUniqueId());
        for (Scoreboard sb : boards()) {
            Team t = sb.getEntryTeam(entry);
            if (t != null && RankSorter.isOurs(t.getName())) t.removeEntry(entry);
        }
        Bukkit.getScheduler().runTask(this, this::updateAll);
    }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            load();
            updateAll();
            s.sendMessage(Component.text("CraftWarTAB recargado."));
            return true;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("debug")) {
            if (luckPerms == null) {
                s.sendMessage(Component.text("LuckPerms no está disponible: no hay orden por rangos."));
                return true;
            }
            s.sendMessage(Component.text("Detección de grupos: " + groupDetection + " | las prioridades salen de config.yml"));
            for (Player p : Bukkit.getOnlinePlayers()) {
                Collection<String> groups = luckPerms.groupNames(p, groupDetection);
                List<String> shown = new ArrayList<>();
                for (String g : groups) shown.add(g + "=" + sorter.priorityOf(g));
                Team now = p.getScoreboard().getEntryTeam(p.getName());
                String have = now == null ? "ninguno" : (RankSorter.isOurs(now.getName()) ? now.getName() : now.getName() + " (de otro plugin)");
                s.sendMessage(Component.text(p.getName() + " | grupos " + shown
                        + " | prioridad " + sorter.highestPriority(groups)
                        + " | equipo " + have + " (esperado " + wantedTeam(p) + ")"));
            }
            return true;
        }
        s.sendMessage(Component.text("Uso: /cwtab <reload|debug>"));
        return true;
    }
}
