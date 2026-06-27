package com.obsidianmp.deathswap;

/**
 * Etats possibles d'une partie de DeathSwap.
 */
public enum GameState {
    /** Aucune partie : les joueurs peuvent rejoindre la file. */
    WAITING,
    /** Compte a rebours avant le debut de la partie. */
    COUNTDOWN,
    /** Partie en cours : les swaps ont lieu. */
    PLAYING,
    /** Fin de partie : annonce du vainqueur et nettoyage. */
    ENDING
}
