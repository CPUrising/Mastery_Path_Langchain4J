package com.masterypath.model;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
class ModelSettingsStore {

    record Provider(String id, String name, String baseUrl, String apiKey) {
    }

    record Selection(String providerId, String model, Integer dimension, String collection) {
    }

    record UsedModel(ModelSettings.Kind kind, String model) {
    }

    private static final RowMapper<Provider> PROVIDER = (row, index) ->
            new Provider(row.getString("id"), row.getString("name"),
                    row.getString("base_url"), row.getString("api_key"));
    private static final RowMapper<Selection> SELECTION = (row, index) -> {
        int dimension = row.getInt("dimension");
        Integer nullableDimension = row.wasNull() ? null : dimension;
        return new Selection(row.getString("provider_id"), row.getString("model_name"),
                nullableDimension, row.getString("collection_name"));
    };

    private final JdbcTemplate jdbc;

    List<Provider> providers() {
        return jdbc.query("SELECT * FROM model_provider ORDER BY name, id", PROVIDER);
    }

    Optional<Provider> provider(String id) {
        return jdbc.query("SELECT * FROM model_provider WHERE id = ?", PROVIDER, id)
                .stream().findFirst();
    }

    void saveProvider(Provider provider) {
        jdbc.update("""
                INSERT INTO model_provider (id, name, base_url, api_key) VALUES (?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name, base_url = excluded.base_url, api_key = excluded.api_key
                """, provider.id(), provider.name(), provider.baseUrl(), provider.apiKey());
    }

    boolean providerInUse(String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM model_selection WHERE provider_id = ?
                    UNION ALL SELECT 1 FROM library_embedding WHERE provider_id = ?)
                """, Boolean.class, id, id));
    }

    List<UsedModel> usedModels(String id) {
        return jdbc.query("""
                SELECT kind, model_name FROM model_selection WHERE provider_id = ?
                UNION SELECT 'EMBEDDING', model_name FROM library_embedding WHERE provider_id = ?
                """, (row, index) -> new UsedModel(ModelSettings.Kind.valueOf(row.getString("kind")),
                row.getString("model_name")), id, id);
    }

    Optional<Selection> selection(ModelSettings.Kind kind) {
        return jdbc.query("SELECT * FROM model_selection WHERE kind = ?", SELECTION, kind.name())
                .stream().findFirst();
    }

    @Transactional
    public void select(ModelSettings.Kind kind, Selection selection, boolean adoptLegacy) {
        jdbc.update("""
                INSERT INTO model_selection (kind, provider_id, model_name, dimension, collection_name)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(kind) DO UPDATE SET provider_id = excluded.provider_id,
                    model_name = excluded.model_name, dimension = excluded.dimension,
                    collection_name = excluded.collection_name
                """, kind.name(), selection.providerId(), selection.model(),
                selection.dimension(), selection.collection());
        if (adoptLegacy) {
            jdbc.update("""
                    UPDATE library_embedding SET provider_id = ?
                    WHERE provider_id IS NULL AND model_name = ? AND dimension = ? AND collection_name = ?
                    """, selection.providerId(), selection.model(), selection.dimension(), selection.collection());
            jdbc.update("""
                    INSERT INTO library_embedding (library_id, provider_id, model_name, dimension, collection_name)
                    SELECT DISTINCT library_id, ?, ?, ?, ? FROM knowledge_document WHERE 1
                    ON CONFLICT(library_id) DO NOTHING
                    """, selection.providerId(), selection.model(), selection.dimension(), selection.collection());
        }
    }

    Optional<Selection> libraryIndex(String libraryId) {
        return jdbc.query("SELECT * FROM library_embedding WHERE library_id = ?", SELECTION, libraryId)
                .stream().findFirst();
    }

    Selection bindLibrary(String libraryId, Selection selection) {
        jdbc.update("""
                INSERT INTO library_embedding (library_id, provider_id, model_name, dimension, collection_name)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT(library_id) DO NOTHING
                """, libraryId, selection.providerId(), selection.model(),
                selection.dimension(), selection.collection());
        return libraryIndex(libraryId).orElseThrow();
    }

    void unbindLibrary(String libraryId) {
        jdbc.update("DELETE FROM library_embedding WHERE library_id = ?", libraryId);
    }
}
