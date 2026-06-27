package com.obsidianmp.deathswap;

import com.obsidianmp.deathswap.util.Messages;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Coeur du mini-jeu DeathSwap : gere la file d'attente, le compte a rebours,
 * la boucle de swaps, les avertissements, les eliminations et la fin de partie.
 */
public class GameManager {

    private final DeathSwapPlugin plugin;
    private final Messages messages;

    private GameState state = GameState.WAITING;

    /** Joueurs en file d'attente (avant le debut). */
    private final Set<UUID> queue = new LinkedHashSet<>();
    /** Joueurs encore en vie dans la partie en cours. */
    private final Set<UUID> alive = new LinkedHashSet<>();
    /** Joueurs ayant participe (vivants + morts) pour le nettoyage final. */
    private final Set<UUID> participants = new HashSet<>();

    private BukkitTask countdownTask;
    private BukkitTask gameTask;

    /** Secondes restantes avant le prochain swap. */
    private int secondsUntilSwap;
    /** Intervalle courant (peut etre reduit progressivement). */
    private int currentInterval;
    /** Nombre de swaps deja effectues. */
    private int swapCount;

    public GameManager(DeathSwapPlugin plugin, Messages messages) {
        this.plugin = plugin;
        this.messages = messages;
    }

    // ================================================================
    //  Accesseurs d'etat
    // ================================================================

    public GameState getState() {
        return state;
    }

    public int getQueueSize() {
        return queue.size();
    }

    public int getAliveCount() {
        return alive.size();
    }

    public int getSecondsUntilSwap() {
        return secondsUntilSwap;
    }

    public boolean isInQueue(Player player) {
        return queue.contains(player.getUniqueId());
    }

    public boolean isParticipant(Player player) {
        return participants.contains(player.getUniqueId());
    }

    public boolean isAlive(Player player) {
        return alive.contains(player.getUniqueId());
    }

    // ================================================================
    //  File d'attente
    // ================================================================

    /** @return true si le joueur a bien rejoint la file. */
    public boolean join(Player player) {
        if (state != GameState.WAITING) {
            messages.send(player, "cannot-join-running");
            return false;
        }
        if (!queue.add(player.getUniqueId())) {
            messages.send(player, "already-joined");
            return false;
        }
        messages.send(player, "joined", Messages.of("count", String.valueOf(queue.size())));
        broadcastQueue("broadcast-join", player.getName(), queue.size());
        return true;
    }

    /** @return true si le joueur a bien quitte la file. */
    public boolean leaveQueue(Player player) {
        if (!queue.remove(player.getUniqueId())) {
            messages.send(player, "not-in-queue");
            return false;
        }
        messages.send(player, "left");
        broadcastQueue("broadcast-leave", player.getName(), queue.size());
        return true;
    }

    private void broadcastQueue(String key, String name, int count) {
        String msg = messages.getPrefix() + messages.raw(key, Messages.of(
                "player", name,
                "count", String.valueOf(count)));
        for (UUID id : queue) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                p.sendMessage(msg);
            }
        }
    }

    // ================================================================
    //  Demarrage
    // ================================================================

    /**
     * Lance le compte a rebours puis la partie.
     * @param admin l'auteur de la commande (pour le monde par defaut), peut etre null.
     * @return true si le demarrage a ete accepte.
     */
    public boolean start(Player admin) {
        if (state != GameState.WAITING) {
            if (admin != null) {
                messages.send(admin, "already-running");
            }
            return false;
        }

        int minPlayers = Math.max(2, plugin.getConfig().getInt("min-players", 2));
        List<Player> online = collectOnlineFromQueue();
        if (online.size() < minPlayers) {
            if (admin != null) {
                messages.send(admin, "not-enough-players", Messages.of(
                        "min", String.valueOf(minPlayers),
                        "current", String.valueOf(online.size())));
            }
            return false;
        }

        state = GameState.COUNTDOWN;
        int countdown = Math.max(1, plugin.getConfig().getInt("start-countdown", 10));

        for (Player p : online) {
            messages.send(p, "game-starting", Messages.of("seconds", String.valueOf(countdown)));
        }

        countdownTask = new BukkitRunnable() {
            int remaining = countdown;

            @Override
            public void run() {
                if (state != GameState.COUNTDOWN) {
                    cancel();
                    return;
                }
                if (remaining <= 0) {
                    cancel();
                    beginGame();
                    return;
                }
                if (remaining <= 5 || remaining % 5 == 0) {
                    for (Player p : collectOnlineFromQueue()) {
                        messages.send(p, "countdown", Messages.of("seconds", String.valueOf(remaining)));
                        playSound(p, getWarningSound());
                    }
                }
                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);

        return true;
    }

    private List<Player> collectOnlineFromQueue() {
        List<Player> list = new ArrayList<>();
        for (UUID id : queue) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                list.add(p);
            }
        }
        return list;
    }

    /** Mise en place effective de la partie a la fin du compte a rebours. */
    private void beginGame() {
        List<Player> players = collectOnlineFromQueue();
        int minPlayers = Math.max(2, plugin.getConfig().getInt("min-players", 2));
        if (players.size() < minPlayers) {
            // Trop de deconnexions pendant le compte a rebours : on annule.
            for (Player p : players) {
                messages.send(p, "not-enough-players", Messages.of(
                        "min", String.valueOf(minPlayers),
                        "current", String.valueOf(players.size())));
            }
            resetToWaiting();
            return;
        }

        alive.clear();
        participants.clear();

        World world = resolveWorld(players.get(0));
        Location center = computeCenter(world);
        int spreadRadius = plugin.getConfig().getInt("spread-radius", 0);

        for (Player p : players) {
            UUID id = p.getUniqueId();
            alive.add(id);
            participants.add(id);
            preparePlayer(p);
            if (spreadRadius > 0) {
                p.teleport(randomSpreadLocation(world, center, spreadRadius));
            }
        }

        queue.clear();
        swapCount = 0;
        currentInterval = computeBaseInterval();
        secondsUntilSwap = currentInterval;
        state = GameState.PLAYING;

        for (Player p : alive()) {
            messages.send(p, "game-started");
            messages.send(p, "next-swap", Messages.of("seconds", String.valueOf(secondsUntilSwap)));
        }

        startGameLoop();
    }

    private void preparePlayer(Player p) {
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        p.setHealth(getMaxHealth(p));
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setExhaustion(0f);
        p.setFireTicks(0);
        p.setLevel(0);
        p.setExp(0f);
        p.setFallDistance(0f);
        p.getActivePotionEffects().forEach(e -> p.removePotionEffect(e.getType()));
    }

    @SuppressWarnings("deprecation")
    private double getMaxHealth(Player p) {
        if (p.getAttribute(Attribute.GENERIC_MAX_HEALTH) != null) {
            return p.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue();
        }
        return 20.0D;
    }

    private World resolveWorld(Player fallback) {
        String configured = plugin.getConfig().getString("world", "");
        if (configured != null && !configured.isEmpty()) {
            World w = Bukkit.getWorld(configured);
            if (w != null) {
                return w;
            }
            plugin.getLogger().warning("Monde '" + configured + "' introuvable, utilisation du monde du joueur.");
        }
        return fallback.getWorld();
    }

    private Location computeCenter(World world) {
        return world.getSpawnLocation();
    }

    private Location randomSpreadLocation(World world, Location center, int radius) {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double angle = rnd.nextDouble() * 2 * Math.PI;
        double dist = rnd.nextDouble() * radius;
        int x = (int) (center.getX() + Math.cos(angle) * dist);
        int z = (int) (center.getZ() + Math.sin(angle) * dist);
        int y = world.getHighestBlockYAt(x, z) + 1;
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    // ================================================================
    //  Boucle de jeu (swaps + avertissements)
    // ================================================================

    private void startGameLoop() {
        gameTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (state != GameState.PLAYING) {
                    cancel();
                    return;
                }

                secondsUntilSwap--;

                // Avertissements configures.
                if (isWarningSecond(secondsUntilSwap)) {
                    sendSwapWarning(secondsUntilSwap);
                }

                if (secondsUntilSwap <= 0) {
                    performSwap();
                    swapCount++;
                    currentInterval = computeNextInterval();
                    secondsUntilSwap = currentInterval;
                    for (Player p : alive()) {
                        messages.send(p, "next-swap", Messages.of("seconds", String.valueOf(secondsUntilSwap)));
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private boolean isWarningSecond(int second) {
        if (second <= 0) {
            return false;
        }
        List<Integer> warnings = plugin.getConfig().getIntegerList("warnings");
        return warnings.contains(second);
    }

    private void sendSwapWarning(int second) {
        String title = messages.raw("swap-warning-title");
        String subtitle = messages.raw("swap-warning-subtitle", Messages.of("seconds", String.valueOf(second)));
        Sound sound = getWarningSound();
        for (Player p : alive()) {
            p.sendTitle(title, subtitle, 0, 25, 5);
            playSound(p, sound);
        }
    }

    /**
     * Effectue l'echange cyclique des positions des survivants :
     * joueur[0] -> position de joueur[1] -> ... -> joueur[0].
     */
    private void performSwap() {
        List<Player> players = alive();
        if (players.size() < 2) {
            checkWinCondition();
            return;
        }

        // On melange pour rendre les echanges imprevisibles.
        Collections.shuffle(players, ThreadLocalRandom.current());

        // Sauvegarde des positions avant de teleporter.
        List<Location> locations = new ArrayList<>();
        for (Player p : players) {
            locations.add(p.getLocation().clone());
        }

        int n = players.size();
        Sound swapSound = getSwapSound();
        for (int i = 0; i < n; i++) {
            Player p = players.get(i);
            // Le joueur i prend la position du joueur (i+1) % n -> rotation cyclique.
            Location target = locations.get((i + 1) % n);
            p.setFallDistance(0f);
            p.teleport(target);
            messages.send(p, "swap-done");
            playSound(p, swapSound);
        }
    }

    private int computeBaseInterval() {
        FileConfiguration cfg = plugin.getConfig();
        if (cfg.getBoolean("randomize.enabled", false)) {
            int min = Math.max(1, cfg.getInt("randomize.min", 120));
            int max = Math.max(min, cfg.getInt("randomize.max", 240));
            return ThreadLocalRandom.current().nextInt(min, max + 1);
        }
        return Math.max(1, cfg.getInt("swap-interval", 180));
    }

    private int computeNextInterval() {
        FileConfiguration cfg = plugin.getConfig();
        int base = computeBaseInterval();
        if (cfg.getBoolean("progressive-reduction.enabled", false)) {
            int step = Math.max(0, cfg.getInt("progressive-reduction.step", 15));
            int floor = Math.max(1, cfg.getInt("progressive-reduction.min-interval", 30));
            int reduced = base - (step * swapCount);
            return Math.max(floor, reduced);
        }
        return base;
    }

    // ================================================================
    //  Eliminations
    // ================================================================

    /** Appele par le listener quand un participant meurt. */
    public void handleDeath(Player player) {
        if (state != GameState.PLAYING) {
            return;
        }
        UUID id = player.getUniqueId();
        if (!alive.remove(id)) {
            return;
        }

        // Le joueur devient spectateur.
        player.setGameMode(GameMode.SPECTATOR);
        messages.send(player, "player-eliminated-self");

        for (Player p : alive()) {
            messages.send(p, "player-died", Messages.of(
                    "player", player.getName(),
                    "remaining", String.valueOf(alive.size())));
        }
        // Notifie aussi le mort.
        messages.send(player, "player-died", Messages.of(
                "player", player.getName(),
                "remaining", String.valueOf(alive.size())));

        checkWinCondition();
    }

    /** Appele par le listener quand un participant se deconnecte. */
    public void handleQuit(Player player) {
        UUID id = player.getUniqueId();

        // Si en file d'attente avant la partie.
        if (state == GameState.WAITING || state == GameState.COUNTDOWN) {
            if (queue.remove(id)) {
                broadcastQueue("broadcast-leave", player.getName(), queue.size());
            }
            return;
        }

        if (state == GameState.PLAYING) {
            if (alive.remove(id)) {
                for (Player p : alive()) {
                    messages.send(p, "player-quit-game", Messages.of("player", player.getName()));
                }
                checkWinCondition();
            }
        }
    }

    private void checkWinCondition() {
        if (state != GameState.PLAYING) {
            return;
        }
        if (alive.size() <= 1) {
            endGame();
        }
    }

    // ================================================================
    //  Fin de partie
    // ================================================================

    private void endGame() {
        state = GameState.ENDING;
        cancelTasks();

        Player winner = null;
        if (alive.size() == 1) {
            UUID id = alive.iterator().next();
            winner = Bukkit.getPlayer(id);
        }

        String announcement;
        if (winner != null) {
            announcement = messages.getPrefix() + messages.raw("winner", Messages.of("player", winner.getName()));
        } else {
            announcement = messages.getPrefix() + messages.raw("no-winner");
        }

        // Annonce a tous les participants (survivants + spectateurs).
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                p.sendMessage(announcement);
            }
        }
        Bukkit.broadcastMessage(announcement);

        // Renvoie tout le monde au lobby apres un court delai, puis reset.
        new BukkitRunnable() {
            @Override
            public void run() {
                teleportParticipantsToLobby();
                resetToWaiting();
            }
        }.runTaskLater(plugin, 60L);
    }

    /** Arret administrateur immediat. */
    public boolean stop(Player admin) {
        if (state == GameState.WAITING) {
            if (admin != null) {
                messages.send(admin, "no-game-running");
            }
            return false;
        }
        cancelTasks();
        String msg = messages.getPrefix() + messages.raw("game-stopped");
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                p.sendMessage(msg);
            }
        }
        teleportParticipantsToLobby();
        resetToWaiting();
        return true;
    }

    /** Arret force (desactivation du plugin), sans message ni teleportation. */
    public void forceShutdown() {
        cancelTasks();
        resetToWaiting();
    }

    private void teleportParticipantsToLobby() {
        Location lobby = getLobby();
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p == null || !p.isOnline()) {
                continue;
            }
            p.setGameMode(GameMode.SURVIVAL);
            if (lobby != null) {
                p.teleport(lobby);
                messages.send(p, "lobby-teleport");
            }
        }
    }

    private void resetToWaiting() {
        cancelTasks();
        state = GameState.WAITING;
        alive.clear();
        participants.clear();
        swapCount = 0;
        secondsUntilSwap = 0;
        currentInterval = 0;
    }

    private void cancelTasks() {
        if (countdownTask != null) {
            countdownTask.cancel();
            countdownTask = null;
        }
        if (gameTask != null) {
            gameTask.cancel();
            gameTask = null;
        }
    }

    // ================================================================
    //  Lobby
    // ================================================================

    public void setLobby(Player player) {
        Location loc = player.getLocation();
        FileConfiguration cfg = plugin.getConfig();
        cfg.set("lobby.set", true);
        cfg.set("lobby.world", loc.getWorld().getName());
        cfg.set("lobby.x", loc.getX());
        cfg.set("lobby.y", loc.getY());
        cfg.set("lobby.z", loc.getZ());
        cfg.set("lobby.yaw", (double) loc.getYaw());
        cfg.set("lobby.pitch", (double) loc.getPitch());
        plugin.saveConfig();
        messages.send(player, "lobby-set");
    }

    public Location getLobby() {
        FileConfiguration cfg = plugin.getConfig();
        if (!cfg.getBoolean("lobby.set", false)) {
            return null;
        }
        World world = Bukkit.getWorld(cfg.getString("lobby.world", ""));
        if (world == null) {
            return null;
        }
        return new Location(
                world,
                cfg.getDouble("lobby.x"),
                cfg.getDouble("lobby.y"),
                cfg.getDouble("lobby.z"),
                (float) cfg.getDouble("lobby.yaw"),
                (float) cfg.getDouble("lobby.pitch"));
    }

    // ================================================================
    //  Config reload
    // ================================================================

    public void onConfigReloaded() {
        // La partie en cours continue ; les nouveaux reglages s'appliquent
        // au prochain calcul d'intervalle. Rien d'autre a faire ici.
    }

    // ================================================================
    //  Utilitaires
    // ================================================================

    /** Liste vivante (copie) des joueurs en vie et en ligne. */
    private List<Player> alive() {
        List<Player> list = new ArrayList<>();
        for (UUID id : alive) {
            Player p = Bukkit.getPlayer(id);
            if (p != null && p.isOnline()) {
                list.add(p);
            }
        }
        return list;
    }

    private Sound getWarningSound() {
        return parseSound(plugin.getConfig().getString("sounds.warning", "BLOCK_NOTE_BLOCK_PLING"));
    }

    private Sound getSwapSound() {
        return parseSound(plugin.getConfig().getString("sounds.swap", "ENTITY_ENDERMAN_TELEPORT"));
    }

    private Sound parseSound(String name) {
        try {
            return Sound.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private void playSound(Player p, Sound sound) {
        if (sound != null) {
            p.playSound(p.getLocation(), sound, 1.0f, 1.0f);
        }
    }
}
