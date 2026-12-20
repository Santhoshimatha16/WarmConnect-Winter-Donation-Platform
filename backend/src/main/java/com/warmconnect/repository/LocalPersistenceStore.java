package com.warmconnect.repository;

import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

@Component
@Profile("local")
public class LocalPersistenceStore {

    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public LocalPersistenceStore(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(MapperFeature.USE_ANNOTATIONS);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS warmconnect_local_records (
                    record_type VARCHAR(80) NOT NULL,
                    record_key VARCHAR(512) NOT NULL,
                    payload CLOB NOT NULL,
                    PRIMARY KEY (record_type, record_key)
                )
                """);
    }

    public <T> List<T> loadAll(String recordType, Class<T> recordClass) {
        List<String> payloads = jdbcTemplate.query(
                "SELECT payload FROM warmconnect_local_records WHERE record_type = ?",
                (resultSet, rowNumber) -> resultSet.getString("payload"),
                recordType);
        return payloads.stream()
                .map(payload -> deserialize(payload, recordClass))
                .toList();
    }

    public void save(String recordType, String recordKey, Object record) {
        try {
            String payload = objectMapper.writeValueAsString(record);
            jdbcTemplate.update(
                    """
                    MERGE INTO warmconnect_local_records (record_type, record_key, payload)
                    KEY (record_type, record_key)
                    VALUES (?, ?, ?)
                    """,
                    recordType,
                    recordKey,
                    payload);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not persist local " + recordType + " data", exception);
        }
    }

    private <T> T deserialize(String payload, Class<T> recordClass) {
        try {
            return objectMapper.readValue(payload, recordClass);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not load persisted local " + recordClass.getSimpleName()
                            + " data",
                    exception);
        }
    }
}
