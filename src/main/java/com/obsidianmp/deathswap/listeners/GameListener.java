package com.obsidianmp.deathswap.listeners;

import com.obsidianmp.deathswap.GameManager;
import com.obsidianmp.deathswap.GameState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Ecoute les evenements de mort, deconnexion et respawn pour mettre
 * a jour l'etat de la partie.
 */
public class GameListener implements Listener {

    private final GameManager gameManager;

    public GameListener(GameManager gameManager) {
        this.gameManager = gameManager;
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getEntity();
        if (gameManager.getState() == GameState.PLAYING && gameManager.isAlive(player)) {
            gameManager.handleDeath(player);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        if (gameManager.isInQueue(player) || gameManager.isParticipant(player)) {
            gameManager.handleQuit(player);
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        // Un joueur mort durant la partie reste spectateur ; on s'assure
        // qu'il reapparaisse au lobby si celui-ci est defini.
        Player player = event.getPlayer();
        if (gameManager.isParticipant(player) && !gameManager.isAlive(player)) {
            if (gameManager.getLobby() != null) {
                event.setRespawnLocation(gameManager.getLobby());
            }
        }
    }
}
