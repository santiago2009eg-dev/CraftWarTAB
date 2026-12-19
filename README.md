# CraftWarTAB 1.2.1

TAB de CraftWarMC Network: header/footer (conectados y ping), prefijos de LuckPerms y orden por rangos.
Paper / Purpur 1.21.10, Java 21. LuckPerms (versión Bukkit) es opcional pero necesario para prefijos y orden.

## Instalación
1. Sube este proyecto a GitHub. En **Actions** se compila y en **Artifacts** descargas `CraftWarTAB-1.2.1.jar`
   (antes de compilar, el workflow ejecuta las pruebas de ordenamiento: si fallan, no genera el jar).
2. Borra el `CraftWarTAB` anterior de `plugins`, pon el nuevo y reinicia el servidor (no uses /reload).
3. Si ya tenías `plugins/CraftWarTAB/config.yml`, copia dentro el bloque `player-sorting` del config nuevo
   (o borra el config viejo para que se genere el nuevo).
4. Crea en LuckPerms los grupos con estos nombres (los nombres se comparan sin mayúsculas, acentos ni guiones,
   así que `co-owner` cuenta como `coowner`):

```
lp creategroup dueno
lp creategroup coowner
lp creategroup manager
lp creategroup sradmin
lp creategroup ownermedia
lp creategroup helper
lp creategroup famoso
lp creategroup media
```
   Si prefieres seguir usando el grupo `owner` en vez de `dueno`, añade `owner: 110` dentro de `player-sorting.groups`.

## Comandos
- `/cwtab reload`: recarga el config (prioridades, formato, header/footer).
- `/cwtab debug`: por cada jugador conectado muestra sus grupos, prioridad y equipo actual (debe coincidir con el esperado).
- Permiso: `craftwartab.admin` (OP por defecto).

## Cómo ordena
Minecraft ordena la lista TAB por el nombre del equipo del scoreboard y, dentro del mismo equipo, por el nombre
del jugador sin distinguir mayúsculas. El plugin mete a cada jugador en un equipo `cwtNNNNN` (NNNNN = 20000 - prioridad),
así que mayor prioridad = equipo que ordena primero. No toca grupos ni permisos de LuckPerms.

## Pruebas de ordenamiento (sin Minecraft)
```
javac -d /tmp/t RankSorter.java tests/SortSelfTest.java
java -cp /tmp/t com.craftwar.tab.SortSelfTest
```
