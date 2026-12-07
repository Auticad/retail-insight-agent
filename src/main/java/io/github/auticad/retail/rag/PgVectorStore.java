package io.github.auticad.retail.rag;

import io.github.auticad.retail.db.Db;
import io.github.auticad.retail.exception.DatabaseException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Vettori su PostgreSQL con l'estensione pgvector (tabella {@code doc_chunks}, migrazione V5).
 *
 * La ricerca è una query come le altre: {@code ORDER BY embedding <=> ? LIMIT k}. L'operatore {@code <=>} è la distanza
 * coseno (1 - coseno), quindi la somiglianza si ottiene con {@code 1 - distanza}. L'indice HNSW rende la ricerca
 * approssimata: su pochi frammenti non serve ma non cambia i risultati in modo visibile.
 *
 * La stessa classe si usa con due utenti: il proprietario per indicizzare, agent_ro (solo SELECT) per cercare.
 */
public final class PgVectorStore implements VectorStore {

    private final Db db;
    private final int dimensions;

    public PgVectorStore(Db db, int dimensions) {
        this.db = db;
        this.dimensions = dimensions;
    }

    @Override
    public void replaceSource(String source, String model, List<Embedded> chunks) throws DatabaseException {
        for (Embedded e : chunks) {
            if (e.vector().length != dimensions) {
                throw new IllegalArgumentException("il vettore ha " + e.vector().length + " componenti, la colonna ne ha " + dimensions
                        + " (EMBED_DIM e vector(N) devono coincidere)");
            }
        }
        String insert = """
                INSERT INTO doc_chunks (source, chunk_index, title, content, embedding_model, embedding)
                VALUES (?, ?, ?, ?, ?, ?::vector)
                """;
        try (Connection c = db.connect()) {
            c.setAutoCommit(false);
            try (PreparedStatement delete = c.prepareStatement("DELETE FROM doc_chunks WHERE source = ?");
                 PreparedStatement ps = c.prepareStatement(insert)) {
                delete.setString(1, source);
                delete.executeUpdate();
                for (Embedded e : chunks) {
                    Chunk chunk = e.chunk();
                    ps.setString(1, chunk.source());
                    ps.setInt(2, chunk.index());
                    ps.setString(3, chunk.title());
                    ps.setString(4, chunk.text());
                    ps.setString(5, model);
                    ps.setString(6, Vectors.toLiteral(e.vector()));
                    ps.addBatch();
                }
                ps.executeBatch();
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException("salvataggio dei vettori non riuscito: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    @Override
    public List<ScoredChunk> search(float[] query, int k) throws DatabaseException {
        if (k < 1) {
            throw new IllegalArgumentException("k deve essere almeno 1: " + k);
        }
        String literal = Vectors.toLiteral(query);
        String sql = """
                SELECT source, chunk_index, title, content, 1 - (embedding <=> ?::vector) AS score
                FROM doc_chunks
                ORDER BY embedding <=> ?::vector
                LIMIT ?
                """;
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, literal);
            ps.setString(2, literal);
            ps.setInt(3, k);
            List<ScoredChunk> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new ScoredChunk(new Chunk(rs.getString("source"), rs.getInt("chunk_index"),
                            rs.getString("title"), rs.getString("content")), rs.getDouble("score")));
                }
            }
            return out;
        } catch (SQLException e) {
            throw new DatabaseException("ricerca nei documenti non riuscita: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    @Override
    public int count() throws DatabaseException {
        try (Connection c = db.connect(); PreparedStatement ps = c.prepareStatement("SELECT count(*) FROM doc_chunks");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        } catch (SQLException e) {
            throw new DatabaseException("conteggio dei frammenti non riuscito: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    @Override
    public Set<String> models() throws DatabaseException {
        Set<String> out = new TreeSet<>();
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("SELECT DISTINCT embedding_model FROM doc_chunks");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
            return out;
        } catch (SQLException e) {
            throw new DatabaseException("lettura dei modelli di embedding non riuscita: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    @Override
    public List<String> sources() throws DatabaseException {
        List<String> out = new ArrayList<>();
        try (Connection c = db.connect();
             PreparedStatement ps = c.prepareStatement("SELECT DISTINCT source FROM doc_chunks ORDER BY source");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
            return out;
        } catch (SQLException e) {
            throw new DatabaseException("lettura dei documenti non riuscita: " + Db.shortMessage(e) + hint(e), e);
        }
    }

    /** Dice che cosa fare nei tre errori che in pratica capitano: estensione assente, tabella assente, dimensioni diverse. */
    private static String hint(SQLException e) {
        String message = e.getMessage() == null ? "" : e.getMessage();
        if ("42P01".equals(e.getSQLState())) {
            return " (manca la tabella doc_chunks: applica db/migrations/V5__doc_chunks.sql)";
        }
        if ("42704".equals(e.getSQLState()) && message.contains("vector")) {
            return " (l'estensione pgvector non c'è: serve un database con l'immagine pgvector/pgvector:pg16, vedi README)";
        }
        if (message.contains("dimensions")) {
            return " (le dimensioni del vettore non coincidono con la colonna vector(N): controlla EMBED_DIM e il modello)";
        }
        if ("42501".equals(e.getSQLState())) {
            return " (permesso negato: l'indicizzazione richiede l'utente proprietario, non agent_ro)";
        }
        return "";
    }
}
