package com.obsidianmp.deathswap;

import com.obsidianmp.deathswap.commands.DeathSwapCommand;
import com.obsidianmp.deathswap.listeners.GameListener;
import com.obsidianmp.deathswap.util.Messages;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Point d'entree du plugin DeathSwap.
 * Auteur : obsidianmp
 */
public class DeathSwapPlugin extends JavaPlugin {

    private Messages messages;
    private GameManager gameManager;

    @Override
    public void onEnable() {
        // Sauvegarde la configuration par defaut si absente.
        saveDefaultConfig();

        this.messages = new Messages(this);
        this.gameManager = new GameManager(this, messages);

        // Commande principale + tab completion.
        DeathSwapCommand command = new DeathSwapCommand(this, gameManager, messages);
        if (getCommand("deathswap") != null) {
            getCommand("deathswap").setExecutor(command);
            getCommand("deathswap").setTabCompleter(command);
        } else {
            getLogger().severe("La commande 'deathswap' est introuvable dans plugin.yml !");
        }

        // Listeners (mort, deconnexion, respawn).
        getServer().getPluginManager().registerEvents(new GameListener(gameManager), this);

        getLogger().info("DeathSwap active.");
    }

    @Override
    public void onDisable() {
        // Arrete proprement une eventuelle partie en cours.
        if (gameManager != null) {
            gameManager.forceShutdown();
        }
        getLogger().info("DeathSwap desactive.");
    }

    /** Recharge la config et notifie le gestionnaire de partie. */
    public void reloadAll() {
        reloadConfig();
        messages.reload();
        gameManager.onConfigReloaded();
    }

    public Messages getMessages() {
        return messages;
    }

    public GameManager getGameManager() {
        return gameManager;
    }
}
