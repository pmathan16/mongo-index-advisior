package com.example.mongo.db.index.efficiency.model;

import java.util.List;

public record IndexAdviceResult(
	SuggestionAction action,
	QueryShape parsedQueryShape,
	List<IndexField> recommendedIndex,
	String recommendedCreateIndexCommand,
	String summary,
	String costBenefitAnalysis,
	List<String> matchedIndexes,
	List<String> redundantIndexes,
	List<String> redAlerts,
	List<IndexMetadata> existingIndexes
) {
}
