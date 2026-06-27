package com.obsidianmp.deathswap.util;

import com.obsidianmp.deathswap.DeathSwapPlugin;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;

import java.util.HashMap;
import java.util.Map;

/**
 * Gestion centralisee des messages personnalisables (config.yml).
 */
public class Messages {

    private final DeathSwapPlugin plugin;
    private String prefix = "";

    public Messages(DeathSwapPlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.prefix = color(plugin.getConfig().getString("messages.prefix", ""));
    }

    /** Traduit les codes couleur '&'. */
    public static String color(String input) {
        if (input == null) {
            return "";
        }
        return ChatColor.translateAlternateColorCodes('&', input);
    }

    /** Recupere un message brut (sans prefixe) depuis la config. */
    public String raw(String key) {
        String value = plugin.getConfig().getString("messages." + key, "&c[message manquant: " + key + "]");
        return color(value);
    }

    /** Recupere un message avec remplacement de variables (sans prefixe). */
    public String raw(String key, Map<String, String> placeholders) {
        String value = raw(key);
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                value = value.replace("%" + entry.getKey() + "%", entry.getValue());
            }
        }
        return value;
    }

    /** Envoie un message avec prefixe a un destinataire. */
    public void send(CommandSender target, String key) {
        target.sendMessage(prefix + raw(key));
    }

    /** Envoie un message avec prefixe et variables. */
    public void send(CommandSender target, String key, Map<String, String> placeholders) {
        target.sendMessage(prefix + raw(key, placeholders));
    }

    public String getPrefix() {
        return prefix;
    }

    /** Petit utilitaire pour construire une map de placeholders. */
    public static Map<String, String> of(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }
}
