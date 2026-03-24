package com.example.mongo.db.index.efficiency.service;

import com.example.mongo.db.index.efficiency.config.MongoSourceProperties;
import com.example.mongo.db.index.efficiency.config.MongoSourceRegistry;
import com.example.mongo.db.index.efficiency.model.IndexField;
import com.example.mongo.db.index.efficiency.model.IndexMetadata;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.bson.Document;
import org.springframework.stereotype.Service;

@Service
public class MongoMetadataService {

	private final MongoSourceRegistry sourceRegistry;

	public MongoMetadataService(MongoSourceRegistry sourceRegistry) {
		this.sourceRegistry = sourceRegistry;
	}

	public List<String> listSources() {
		return sourceRegistry.sourceNames().stream().sorted().toList();
	}

	public List<String> listCollections(String sourceName) {
		MongoSourceProperties sourceProperties = sourceRegistry.get(sourceName);
		try (MongoClient client = MongoClients.create(sourceProperties.uri())) {
			return client.getDatabase(sourceProperties.database())
				.listCollectionNames()
				.into(new ArrayList<>())
				.stream()
				.sorted()
				.toList();
		}
	}

	public List<IndexMetadata> fetchIndexes(String sourceName, String collectionName) {
		MongoSourceProperties sourceProperties = sourceRegistry.get(sourceName);

		try (MongoClient client = MongoClients.create(sourceProperties.uri())) {
			MongoDatabase database = client.getDatabase(sourceProperties.database());
			MongoCollection<Document> collection = database.getCollection(collectionName);

			Map<String, Long> usageByIndexName = collection.aggregate(List.of(new Document("$indexStats", new Document())))
				.into(new ArrayList<>())
				.stream()
				.collect(
					Collectors.toMap(
						document -> document.getString("name"),
						document -> {
							Document accesses = document.get("accesses", Document.class);
							if (accesses == null || !(accesses.get("ops") instanceof Number operations)) {
								return 0L;
							}
							return operations.longValue();
						}
					)
				);

			Document collectionStats = database.runCommand(new Document("collStats", collectionName));
			Document indexSizes = collectionStats.get("indexSizes", Document.class);

			List<IndexMetadata> indexes = new ArrayList<>();
			for (Document indexDocument : collection.listIndexes()) {
				Document keyDocument = indexDocument.get("key", Document.class);
				List<IndexField> fields = keyDocument.entrySet()
					.stream()
					.map(entry -> new IndexField(entry.getKey(), ((Number) entry.getValue()).intValue()))
					.toList();

				String name = indexDocument.getString("name");
				double sizeMb = 0.0;
				if (indexSizes != null && indexSizes.get(name) instanceof Number indexSize) {
					sizeMb = indexSize.doubleValue() / (1024 * 1024);
				}

				indexes.add(
					new IndexMetadata(
						name,
						fields,
						indexDocument.getBoolean("unique", false),
						usageByIndexName.getOrDefault(name, 0L),
						sizeMb
					)
				);
			}

			return indexes.stream()
				.sorted(Comparator.comparing(IndexMetadata::name))
				.toList();
		}
	}
}
