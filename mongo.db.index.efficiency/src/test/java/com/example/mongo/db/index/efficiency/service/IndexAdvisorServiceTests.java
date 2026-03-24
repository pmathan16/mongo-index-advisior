package com.example.mongo.db.index.efficiency.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.example.mongo.db.index.efficiency.model.AnalysisRequest;
import com.example.mongo.db.index.efficiency.model.FrequencyLevel;
import com.example.mongo.db.index.efficiency.model.IndexField;
import com.example.mongo.db.index.efficiency.model.IndexMetadata;
import com.example.mongo.db.index.efficiency.model.SuggestionAction;
import java.util.List;
import org.junit.jupiter.api.Test;

class IndexAdvisorServiceTests {

	private final CriteriaParserService parserService = new CriteriaParserService();
	private final MongoMetadataService mongoMetadataService = mock(MongoMetadataService.class);
	private final IndexAdvisorService advisorService = new IndexAdvisorService(
		parserService,
		mongoMetadataService,
		64
	);

	@Test
	void returnsNoActionWhenExistingIndexAlreadyCoversQueryShape() {
		when(mongoMetadataService.fetchIndexes("paperflite", "assets")).thenReturn(
			List.of(
				new IndexMetadata(
					"account_asset_createdAt",
					List.of(
						new IndexField("account.$id", 1),
						new IndexField("asset", 1),
						new IndexField("createdAt", -1)
					),
					false,
					42,
					3.5
				)
			)
		);

		var result = advisorService.analyze(
			new AnalysisRequest(
				"paperflite",
				"assets",
				"Criteria.where(\"account.$id\").is(1).and(\"asset\").is(2)",
				"{\"createdAt\": -1}",
				null,
				FrequencyLevel.HIGH
			)
		);

		assertThat(result.action()).isEqualTo(SuggestionAction.NO_ACTION);
		assertThat(result.matchedIndexes()).containsExactly("account_asset_createdAt");
	}

	@Test
	void returnsEditExistingWhenSingleFieldPrefixCanBeExtended() {
		when(mongoMetadataService.fetchIndexes("paperflite", "assets")).thenReturn(
			List.of(
				new IndexMetadata("_id_", List.of(new IndexField("_id", 1)), true, 100, 1.0),
				new IndexMetadata("account_idx", List.of(new IndexField("account.$id", 1)), false, 8, 2.0)
			)
		);

		var result = advisorService.analyze(
			new AnalysisRequest(
				"paperflite",
				"assets",
				"Criteria.where(\"account.$id\").is(1).and(\"asset\").is(2)",
				null,
				"createdAt",
				FrequencyLevel.MEDIUM
			)
		);

		assertThat(result.action()).isEqualTo(SuggestionAction.EDIT_EXISTING);
		assertThat(result.redundantIndexes()).contains("account_idx");
		assertThat(result.recommendedCreateIndexCommand()).contains("background: true");
	}
}
