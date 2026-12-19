package com.craftwar.tab;

import java.util.*;

/**
 * Prueba offline del orden. Reproduce el comparador del cliente de Minecraft:
 * primero el nombre del equipo (alfabético) y luego el nombre del jugador sin distinguir mayúsculas.
 * Se ejecuta sin Minecraft ni Bukkit:  java -cp <clases> com.craftwar.tab.SortSelfTest
 */
public final class SortSelfTest {

    private static int failures = 0;
    private static int checks = 0;

    private record Player(String name, List<String> groups) {}

    private static void check(boolean ok, String msg) {
        checks++;
        if (!ok) { failures++; System.out.println("  FALLO: " + msg); }
    }

    private static List<Player> clientOrder(List<Player> players, RankSorter s) {
        List<Player> out = new ArrayList<>(players);
        out.sort(Comparator
                .comparing((Player p) -> RankSorter.teamName(s.highestPriority(p.groups())))
                .thenComparing(p -> p.name(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    public static void main(String[] args) {
        Map<String, Integer> cfg = new LinkedHashMap<>();
        cfg.put("dueno", 110); cfg.put("coowner", 100); cfg.put("manager", 90); cfg.put("sradmin", 80);
        cfg.put("admin", 70); cfg.put("mod", 60); cfg.put("ownermedia", 50); cfg.put("helper", 40);
        cfg.put("famoso", 30); cfg.put("media", 20); cfg.put("default", 10);
        RankSorter s = new RankSorter(cfg, 0);

        String[] ranks = {"dueno", "coowner", "manager", "sradmin", "admin", "mod",
                "ownermedia", "helper", "famoso", "media", "default"};

        // 1) Dos jugadores por rango, mezclados al azar muchas veces: el resultado siempre es el mismo.
        List<Player> all = new ArrayList<>();
        for (String r : ranks) {
            all.add(new Player("zeta_" + r, List.of(r)));
            all.add(new Player("Alfa_" + r, List.of(r)));
        }
        List<Player> expected = clientOrder(all, s);
        Random rnd = new Random(42);
        for (int i = 0; i < 500; i++) {
            List<Player> shuffled = new ArrayList<>(all);
            Collections.shuffle(shuffled, rnd);
            check(clientOrder(shuffled, s).equals(expected), "el orden depende del orden de conexión (iteración " + i + ")");
        }
        System.out.println("Orden resultante en la lista TAB (11 rangos x 2 jugadores):");
        int n = 1;
        for (Player p : expected) {
            System.out.printf("  %2d. %-18s grupo=%-10s prioridad=%-4d equipo=%s%n", n++, p.name(), p.groups().get(0),
                    s.highestPriority(p.groups()), RankSorter.teamName(s.highestPriority(p.groups())));
        }
        for (int i = 0; i < ranks.length; i++) {
            check(expected.get(i * 2).name().equals("Alfa_" + ranks[i]), "primero va Alfa_" + ranks[i]);
            check(expected.get(i * 2 + 1).name().equals("zeta_" + ranks[i]), "después va zeta_" + ranks[i]);
        }

        // 2) Alfabético dentro del mismo rango, sin distinguir mayúsculas.
        List<Player> admins = List.of(new Player("steve", List.of("admin")), new Player("Bob", List.of("admin")),
                new Player("alex", List.of("admin")), new Player("Zed", List.of("admin")));
        List<String> names = clientOrder(admins, s).stream().map(Player::name).toList();
        check(names.equals(List.of("alex", "Bob", "steve", "Zed")), "alfabético en el mismo rango: " + names);

        // 3) Herencia: el owner hereda todos los grupos inferiores, gana el de mayor prioridad.
        check(s.highestPriority(List.of("dueno", "coowner", "admin", "default")) == 110, "herencia de dueño");
        check(s.highestPriority(List.of("mod", "default")) == 60, "mod hereda default");

        // 4) default siempre al final; grupos desconocidos por debajo de default.
        check(s.highestPriority(List.of("default")) == 10, "default = 10");
        check(s.highestPriority(List.of("vip")) == 0, "grupo desconocido = 0");
        check(s.highestPriority(List.of()) == 0, "sin grupos = desconocido");
        List<Player> low = List.of(new Player("a_vip", List.of("vip")), new Player("z_default", List.of("default")),
                new Player("m_media", List.of("media")));
        List<String> lowNames = clientOrder(low, s).stream().map(Player::name).toList();
        check(lowNames.equals(List.of("m_media", "z_default", "a_vip")), "default debajo de los rangos y desconocidos debajo de default: " + lowNames);

        // 5) Nombres de grupos de LuckPerms con guion, mayúsculas o acentos.
        check(s.priorityOf("co-owner") == 100, "co-owner = coowner");
        check(s.priorityOf("CO_OWNER") == 100, "CO_OWNER = coowner");
        check(s.priorityOf("Dueño") == 110, "Dueño = dueno");
        check(s.priorityOf("OwnerMedia") == 50, "OwnerMedia");

        // 6) Prioridades editables: cambiar el config cambia el orden sin tocar código.
        Map<String, Integer> custom = new HashMap<>(cfg);
        custom.put("helper", 65); // helper por encima de mod
        RankSorter s2 = new RankSorter(custom, 0);
        List<Player> hm = List.of(new Player("mod1", List.of("mod")), new Player("helper1", List.of("helper")));
        check(clientOrder(hm, s2).get(0).name().equals("helper1"), "prioridades editables");

        // 7) Nombres de equipo: ≤16 caracteres, 5 dígitos, el orden alfabético = orden de prioridad.
        for (int p = -9999; p <= 9999; p += 7) {
            String t = RankSorter.teamName(p);
            check(t.length() <= 16 && RankSorter.isOurs(t), "nombre de equipo válido para prioridad " + p);
            if (p + 7 <= 9999) check(t.compareTo(RankSorter.teamName(p + 7)) > 0, "mayor prioridad sale antes (" + p + ")");
        }
        check(RankSorter.teamName(1_000_000).equals(RankSorter.teamName(9999)), "prioridad fuera de rango se limita");
        check(!RankSorter.isOurs("PVP-abc") && !RankSorter.isOurs("cwt123"), "no reclama equipos de otros plugins");

        // 8) CO-OWNER siempre antes que MANAGER, con cualquier nombre de jugador (orden alfabético solo dentro del rango).
        String[] coNames = {"Zed", "Pato_EG", "zzz", "Mario", "AAA_co"};
        String[] mgNames = {"Aaron", "alex", "Bob", "aaa_mg", "Ana"};
        List<Player> mix = new ArrayList<>();
        for (String nm : coNames) mix.add(new Player(nm, List.of("co-owner")));
        for (String nm : mgNames) mix.add(new Player(nm, List.of("manager")));
        for (int i = 0; i < 200; i++) {
            Collections.shuffle(mix, rnd);
            List<Player> ordered = clientOrder(mix, s);
            int lastCo = -1, firstMg = Integer.MAX_VALUE;
            for (int k = 0; k < ordered.size(); k++) {
                if (ordered.get(k).groups().get(0).equals("co-owner")) lastCo = k; else firstMg = Math.min(firstMg, k);
            }
            check(lastCo < firstMg, "CO-OWNER debe ir antes que cualquier MANAGER (iteración " + i + ")");
        }
        List<Player> ordered = clientOrder(mix, s);
        System.out.println("CO-OWNER vs MANAGER (nombres mezclados a propósito):");
        n = 1;
        for (Player p : ordered) System.out.printf("  %2d. %-8s %s%n", n++, p.name(), p.groups().get(0));

        // 9) Herencia al revés (el grupo manager hereda de coowner) y comodines: no deben subir el rango.
        //    Con "direct" solo cuentan los grupos asignados directamente al jugador.
        Map<String, List<String>> parents = Map.of(
                "manager", List.of("coowner", "default"),   // manager hereda coowner (herencia "al revés")
                "coowner", List.of("manager", "default"),
                "default", List.of());
        List<String> directManager = List.of("manager");
        check(s.highestPriority(directManager) == 90, "direct: un jugador manager vale 90 aunque su grupo herede coowner");
        Set<String> inherited = RankSorter.expandInherited(directManager, g -> parents.getOrDefault(g, List.of()));
        check(inherited.containsAll(List.of("manager", "coowner", "default")), "expandInherited recorre la herencia");
        check(s.highestPriority(inherited) == 100, "inherited sí subiría a manager a 100 (por eso el modo por defecto es direct)");
        check(RankSorter.expandInherited(List.of("a"), g -> g.equals("a") ? List.of("b") : List.of("a")).size() == 2, "protección contra ciclos");
        List<Player> rev = List.of(new Player("Aaron", directManager), new Player("Zed", List.of("coowner")));
        check(clientOrder(rev, s).get(0).name().equals("Zed"), "Zed (coowner) antes que Aaron (manager) aunque Aaron sea alfabéticamente primero");

        System.out.println();
        System.out.println(checks + " comprobaciones, " + failures + " fallos.");
        if (failures > 0) System.exit(1);
        System.out.println("TODO OK");
    }
}
