package io.github.auticad.retail.agent;

import io.github.auticad.retail.db.Db;

/**
 * Esercizio 27.5: la memoria a lungo termine sul database. Usa la connessione NORMALE (utente retail), non quella
 * di sola lettura: la tabella agent_memory la può scrivere soltanto lei. Serve la migrazione V4.
 * Dopo l'esecuzione controlla in psql: SELECT user_id, mem_key, mem_value, expires_at FROM agent_memory;
 */
public class Es27Lungo {

    public static void main(String[] args) throws Exception {
        JdbcMemoryStore memoria = new JdbcMemoryStore(Db.fromEnv());
        String utente = "es27-prova";
        memoria.forget(utente);                                                     // si parte da zero

        memoria.remember(utente, "formato_report", "tabella breve", 30);
        System.out.println("dopo il primo salvataggio:  " + memoria.recall(utente));
        memoria.remember(utente, "formato_report", "tabella breve con le variazioni", 30);
        System.out.println("dopo l'aggiornamento:       " + memoria.recall(utente));

        try {
            memoria.remember(utente, "contatto", "mario.rossi@example.com", 30);
        } catch (IllegalArgumentException e) {
            System.out.println("rifiutato: " + e.getMessage());
        }
        System.out.println("strumenti per il modello:   " + memoria.toolsFor(utente).stream().map(Tool::name).toList());
        System.out.println("cancellati: " + memoria.forget(utente) + " fatti; dopo: " + memoria.recall(utente));
    }
}
