package io.github.auticad.retail.rag;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Esercizio 29.2: come si divide un documento. Si provano due misure e si guarda dove cadono i confini e quanto testo si ripete. */
public class Es29Chunking {

    public static void main(String[] args) throws IOException {
        String testo = Files.readString(Path.of("docs", "company", "policy-resi.md"));
        System.out.println("documento: " + testo.length() + " caratteri");
        for (int[] misura : new int[][]{{400, 100}, {200, 0}}) {
            List<Chunk> pezzi = new Chunker(misura[0], misura[1]).split("policy-resi.md", testo);
            System.out.println("\nmassimo " + misura[0] + ", sovrapposizione " + misura[1] + ": " + pezzi.size() + " frammenti");
            for (Chunk c : pezzi) {
                System.out.println("--- #" + c.index() + " (" + c.text().length() + " caratteri), titolo: " + c.title());
                System.out.println(c.text());
            }
        }
    }
}
