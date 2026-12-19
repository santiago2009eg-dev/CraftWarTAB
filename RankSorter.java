package com.craftwar.tab;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Lógica pura (sin Bukkit) del orden de la lista TAB.
 *
 * Minecraft ordena la lista TAB por el NOMBRE del equipo del scoreboard (orden alfabético) y,
 * dentro del mismo equipo, por el nombre del jugador sin distinguir mayúsculas. Por eso cada
 * prioridad se convierte en un nombre de equipo que, ordenado alfabéticamente, deja primero
 * la prioridad más alta: "cwt" + (20000 - prioridad). Ej.: 110 -> cwt19890, 10 -> cwt19990.
 */
final class RankSorter {

    static final String TEAM_PREFIX = "cwt";

    private final Map<String, Integer> priorities = new HashMap<>();
    private final int unknownPriority;

    RankSorter(Map<String, Integer> configured, int unknownPriority) {
        for (Map.Entry<String, Integer> e : configured.entrySet()) {
            priorities.put(normalize(e.getKey()), e.getValue());
        }
        this.unknownPriority = unknownPriority;
    }

    /** "Dueño", "co-owner", "CO_OWNER" -> "dueno", "coowner", "coowner". */
    static String normalize(String s) {
        if (s == null) return "";
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    int priorityOf(String group) {
        Integer p = priorities.get(normalize(group));
        return p != null ? p : unknownPriority;
    }

    /** Prioridad más alta entre los grupos que tiene el jugador (sin grupos = desconocido). */
    int highestPriority(Collection<String> groups) {
        if (groups == null || groups.isEmpty()) return unknownPriority;
        int best = Integer.MIN_VALUE;
        for (String g : groups) best = Math.max(best, priorityOf(g));
        return best;
    }

    /** Grupos directos + todos los que heredan de ellos (con protección contra ciclos). */
    static Set<String> expandInherited(Collection<String> direct, Function<String, Collection<String>> parentsOf) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>(direct);
        while (!queue.isEmpty()) {
            String g = queue.poll();
            if (!seen.add(g)) continue;
            queue.addAll(parentsOf.apply(g));
        }
        return seen;
    }

    /** Nombre de equipo (8 caracteres) cuyo orden alfabético equivale a "mayor prioridad primero". */
    static String teamName(int priority) {
        int clamped = Math.max(-9999, Math.min(9999, priority));
        return TEAM_PREFIX + (20000 - clamped);
    }

    static boolean isOurs(String teamName) {
        return teamName != null && teamName.matches(TEAM_PREFIX + "\\d{5}");
    }
}
