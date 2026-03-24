package com.example.mongo.db.index.efficiency.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record AnalysisRequest(
	@NotBlank String dataSource,
	@NotBlank String collectionName,
	@NotBlank String criteria,
	String sortCriteria,
	String rangeCriteria,
	@NotNull FrequencyLevel expectedFrequency
) {
}
