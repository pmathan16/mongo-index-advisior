package com.example.mongo.db.index.efficiency.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.mongo.db.index.efficiency.model.AnalysisRequest;
import com.example.mongo.db.index.efficiency.model.FrequencyLevel;
import com.example.mongo.db.index.efficiency.model.QueryShape;
import org.junit.jupiter.api.Test;

class CriteriaParserServiceTests {

	private final CriteriaParserService criteriaParserService = new CriteriaParserService();

	@Test
	void parsesSpringCriteriaAndSupplementalSortRangeInputs() {
		AnalysisRequest request = new AnalysisRequest(
			"paperflite",
			"assets",
			"""
				Criteria.where("account.$id").is(new ObjectId(assetEntity.getAccount().getId()))
					.and("asset").is(new ObjectId(assetEntity.getId()))
				""",
			"{\"createdAt\": -1}",
			"updatedAt",
			FrequencyLevel.HIGH
		);

		QueryShape shape = criteriaParserService.parse(request);

		assertThat(shape.equalityFields()).extracting("name").containsExactly("account.$id", "asset");
		assertThat(shape.sortFields()).extracting("name").containsExactly("createdAt");
		assertThat(shape.sortFields()).extracting("direction").containsExactly(-1);
		assertThat(shape.rangeFields()).extracting("name").containsExactly("updatedAt");
	}

	@Test
	void parsesJsonCriteriaWithRangeOperators() {
		AnalysisRequest request = new AnalysisRequest(
			"paperflite",
			"assets",
			"{\"tenantId\":\"abc\",\"createdAt\":{\"$gte\":\"2026-01-01\"}}",
			null,
			null,
			FrequencyLevel.MEDIUM
		);

		QueryShape shape = criteriaParserService.parse(request);

		assertThat(shape.equalityFields()).extracting("name").containsExactly("tenantId");
		assertThat(shape.rangeFields()).extracting("name").containsExactly("createdAt");
	}
}
