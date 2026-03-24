package com.example.mongo.db.index.efficiency.config;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class MongoSourceRegistry {

	private final Map<String, MongoSourceProperties> sources;

	public MongoSourceRegistry(
		@Value("${spring.data.paperflite.mongodb.uri}") String paperfliteUri,
		@Value("${spring.data.paperflite.mongodb.database}") String paperfliteDatabase,
		@Value("${spring.data.cleverstory.mongodb.uri}") String cleverstoryUri,
		@Value("${spring.data.cleverstory.mongodb.database}") String cleverstoryDatabase,
		@Value("${spring.data.administration.mongodb.uri}") String administrationUri,
		@Value("${spring.data.administration.mongodb.database}") String administrationDatabase
	) {
		this.sources = new LinkedHashMap<>();
		sources.put("paperflite", new MongoSourceProperties(paperfliteUri, paperfliteDatabase));
		sources.put("cleverstory", new MongoSourceProperties(cleverstoryUri, cleverstoryDatabase));
		sources.put("administration", new MongoSourceProperties(administrationUri, administrationDatabase));
	}

	public Set<String> sourceNames() {
		return sources.keySet();
	}

	public MongoSourceProperties get(String name) {
		MongoSourceProperties properties = sources.get(name);
		if (properties == null) {
			throw new IllegalArgumentException("Unknown data source: " + name);
		}
		return properties;
	}
}
