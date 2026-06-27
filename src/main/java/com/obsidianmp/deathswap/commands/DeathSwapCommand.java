package com.obsidianmp.deathswap.commands;

import com.obsidianmp.deathswap.DeathSwapPlugin;
import com.obsidianmp.deathswap.GameManager;
import com.obsidianmp.deathswap.GameState;
import com.obsidianmp.deathswap.util.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Gestion de la commande /deathswap (alias /ds) et de l'autocompletion.
 */
public class DeathSwapCommand implements CommandExecutor, TabCompleter {

    private static final List<String> PLAYER_SUBS = Arrays.asList("join", "leave", "status");
    private static final List<String> ADMIN_SUBS = Arrays.asList("start", "stop", "setlobby", "reload");

    private final DeathSwapPlugin plugin;
    private final GameManager game;
    private final Messages messages;

    public DeathSwapCommand(DeathSwapPlugin plugin, GameManager game, Messages messages) {
        this.plugin = plugin;
        this.game = game;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "join":
                return handleJoin(sender);
            case "leave":
                return handleLeave(sender);
            case "status":
                return handleStatus(sender);
            case "start":
                return handleStart(sender);
            case "stop":
                return handleStop(sender);
            case "setlobby":
                return handleSetLobby(sender);
            case "reload":
                return handleReload(sender);
            default:
                messages.send(sender, "unknown-command");
                return true;
        }
    }

    // ---------------- Sous-commandes joueur ----------------

    private boolean handleJoin(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return true;
        }
        if (!player.hasPermission("deathswap.play")) {
            messages.send(player, "no-permission");
            return true;
        }
        game.join(player);
        return true;
    }

    private boolean handleLeave(CommandSender sender) {
        Player player = requirePlayer(sender);
        if (player == null) {
            return true;
        }
        game.leaveQueue(player);
        return true;
    }

    private boolean handleStatus(CommandSender sender) {
        switch (game.getState()) {
            case WAITING:
                messages.send(sender, "status-waiting", Messages.of("count", String.valueOf(game.getQueueSize())));
                break;
            case COUNTDOWN:
                messages.send(sender, "status-countdown");
                break;
            case PLAYING:
                messages.send(sender, "status-playing", Messages.of(
                        "alive", String.valueOf(game.getAliveCount()),
                        "seconds", String.valueOf(game.getSecondsUntilSwap())));
                break;
            case ENDING:
                messages.send(sender, "status-ending");
                break;
            default:
                break;
        }
        return true;
    }

    // ---------------- Sous-commandes admin ----------------

    private boolean handleStart(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Player admin = (sender instanceof Player) ? (Player) sender : null;
        if (admin == null) {
            // Demarrage depuis la console : on a besoin d'un monde, fourni par le 1er joueur en file.
            messages.send(sender, "players-only");
            return true;
        }
        game.start(admin);
        return true;
    }

    private boolean handleStop(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Player admin = (sender instanceof Player) ? (Player) sender : null;
        game.stop(admin);
        return true;
    }

    private boolean handleSetLobby(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return true;
        }
        Player player = requirePlayer(sender);
        if (player == null) {
            return true;
        }
        game.setLobby(player);
        return true;
    }

    private boolean handleReload(CommandSender sender) {
        if (!requireAdmin(sender)) {
            return true;
        }
        plugin.reloadAll();
        if (game.getState() == GameState.WAITING) {
            messages.send(sender, "config-reloaded");
        } else {
            messages.send(sender, "reload-during-game");
        }
        return true;
    }

    // ---------------- Aides ----------------

    private void sendHelp(CommandSender sender) {
        messages.send(sender, "usage-header");
        sender.sendMessage(Messages.color("&e/ds join &7- rejoindre la file"));
        sender.sendMessage(Messages.color("&e/ds leave &7- quitter la file"));
        sender.sendMessage(Messages.color("&e/ds status &7- voir l'etat de la partie"));
        if (sender.hasPermission("deathswap.admin")) {
            sender.sendMessage(Messages.color("&e/ds start &7- demarrer la partie"));
            sender.sendMessage(Messages.color("&e/ds stop &7- arreter la partie"));
            sender.sendMessage(Messages.color("&e/ds setlobby &7- definir le lobby de retour"));
            sender.sendMessage(Messages.color("&e/ds reload &7- recharger la configuration"));
        }
    }

    private Player requirePlayer(CommandSender sender) {
        if (!(sender instanceof Player)) {
            messages.send(sender, "players-only");
            return null;
        }
        return (Player) sender;
    }

    private boolean requireAdmin(CommandSender sender) {
        if (!sender.hasPermission("deathswap.admin")) {
            messages.send(sender, "no-permission");
            return false;
        }
        return true;
    }

    // ---------------- Tab completion ----------------

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>(PLAYER_SUBS);
            if (sender.hasPermission("deathswap.admin")) {
                options.addAll(ADMIN_SUBS);
            }
            String prefix = args[0].toLowerCase();
            List<String> result = new ArrayList<>();
            for (String opt : options) {
                if (opt.startsWith(prefix)) {
                    result.add(opt);
                }
            }
            Collections.sort(result);
            return result;
        }
        return Collections.emptyList();
    }
}
