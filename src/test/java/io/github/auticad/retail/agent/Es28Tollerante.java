package io.github.auticad.retail.agent;

/**
 * Esercizio 28.4: i modelli piccoli scrivono JSON con gli apici singoli. Qui si prova a mano la correzione:
 * se il testo non contiene doppi apici, i singoli diventano doppi. È una scelta rischiosa (un apostrofo dentro un valore
 * rompe il JSON): serve a capire che ogni «tolleranza» del parser è una decisione con un costo.
 */
public class Es28Tollerante {

    static String normalizza(String input) {
        return input.contains("\"") ? input : input.replace('\'', '"');
    }

    public static void main(String[] args) {
        ToolBox scatola = new ToolBox(Es.strumenti());
        String grezzo = "{'store_id': 'S3', 'month': '2026-11'}";
        System.out.println("senza correzione: " + scatola.execute("monthly_revenue", grezzo).content());
        System.out.println("con correzione:   " + scatola.execute("monthly_revenue", normalizza(grezzo)).content());
        String apostrofo = "{'store_id': 'S3', 'note': 'l'ultimo mese'}";
        System.out.println("caso che si rompe: " + normalizza(apostrofo) + " -> " + scatola.execute("monthly_revenue", normalizza(apostrofo)).content());
    }
}
