package com.example.mongo.db.index.efficiency.model;

import java.util.List;

public record QueryShape(
	List<IndexField> equalityFields,
	List<IndexField> sortFields,
	List<IndexField> rangeFields,
	List<String> notes
) {
}
