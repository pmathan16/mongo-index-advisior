package com.example.mongo.db.index.efficiency.model;

import java.util.List;

public record IndexMetadata(
	String name,
	List<IndexField> fields,
	boolean unique,
	long usageCount,
	double sizeMb
) {
}
