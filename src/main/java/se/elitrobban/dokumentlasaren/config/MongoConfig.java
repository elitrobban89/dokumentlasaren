package se.elitrobban.dokumentlasaren.config;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.SearchIndexModel;
import com.mongodb.client.model.SearchIndexType;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import se.elitrobban.dokumentlasaren.service.EmbeddingService;

import java.util.ArrayList;
import java.util.List;

/**
 * Anslutningen till Atlas, samma som MongoConnection i grupparbetet. Text-indexet och
 * vektorindexet skapas när appen startar, om de inte redan finns.
 */
@Configuration
public class MongoConfig {

    public static final String DOCUMENTS = "documents";
    public static final String CHUNKS = "chunks";
    public static final String VECTOR_INDEX = "vector_index";

    private static final Logger log = LoggerFactory.getLogger(MongoConfig.class);

    @Bean(destroyMethod = "close")
    public MongoClient mongoClient(@Value("${mongo.uri}") String uri) {
        if (uri == null || uri.isBlank()) {
            throw new IllegalStateException("MONGO_URI saknas.");
        }
        try {
            return MongoClients.create(uri.strip());
        } catch (IllegalArgumentException e) {
            // Adressen skrivs aldrig ut: den innehåller lösenordet.
            throw new IllegalStateException("MONGO_URI har fel format: " + e.getMessage()
                    + ". Tecken som % @ : / ? # i lösenordet måste skrivas som %25 %40 %3A %2F %3F %23.", e);
        }
    }

    @Bean
    public MongoDatabase mongoDatabase(MongoClient client, @Value("${mongo.database}") String name) {
        return client.getDatabase(name);
    }

    // Ett fel här stoppar inte appen: sökningarna svarar då med ett fel tills indexen finns.
    @Bean
    public ApplicationRunner createIndexes(MongoDatabase database) {
        return _ -> {
            try {
                createSearchIndexes(database);
            } catch (RuntimeException e) {
                log.warn("Kunde inte skapa indexen i Atlas: {}", e.getMessage());
            }
        };
    }

    static void createSearchIndexes(MongoDatabase database) {
        // Text-index för fulltextsökningen. Svenska, så att t.ex. "bilar" också hittar "bil".
        database.getCollection(DOCUMENTS).createIndex(
                Indexes.compoundIndex(Indexes.text("fileName"), Indexes.text("content")),
                new IndexOptions().defaultLanguage("swedish"));

        if (!database.listCollectionNames().into(new ArrayList<>()).contains(CHUNKS)) {
            database.createCollection(CHUNKS);
        }
        MongoCollection<Document> chunks = database.getCollection(CHUNKS);

        for (Document index : chunks.listSearchIndexes()) {
            if (VECTOR_INDEX.equals(index.getString("name"))) {
                return; // Vektorindexet finns redan
            }
        }

        Document vectorField = new Document("type", "vector")
                .append("path", "embedding")
                .append("numDimensions", EmbeddingService.DIMENSIONS)
                .append("similarity", "cosine");
        chunks.createSearchIndexes(List.of(new SearchIndexModel(
                VECTOR_INDEX, new Document("fields", List.of(vectorField)), SearchIndexType.vectorSearch())));
        log.info("Vektorindexet {} skapat. Atlas behöver någon minut innan det går att söka.", VECTOR_INDEX);
    }
}
