package io.github.auticad.retail.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import java.util.List;

/**
 * Esercizio 25.1: il corpo della richiesta HTTP che il programma manda al servizio quando offre uno strumento.
 * Non parte nessuna chiamata di rete: si costruisce solo il testo JSON.
 */
public class Es25Richiesta {

    public static void main(String[] args) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ToolChatClient client = new ToolChatClient("http://localhost:11434/v1", "ollama", "llama3.2:latest", 0.1);
        ArrayNode messaggi = mapper.createArrayNode();
        messaggi.addObject().put("role", "user").put("content", "Quanto ha fatturato Desio a novembre?");
        String corpo = client.requestBody(messaggi, List.of(Es.strumento("list_stores")), null);
        System.out.println(mapper.readTree(corpo).toPrettyString());
    }
}
