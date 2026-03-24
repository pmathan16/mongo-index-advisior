package com.example.mongo.db.index.efficiency.service;

import com.example.mongo.db.index.efficiency.model.AnalysisRequest;
import com.example.mongo.db.index.efficiency.model.IndexAdviceResult;
import com.example.mongo.db.index.efficiency.model.IndexField;
import com.example.mongo.db.index.efficiency.model.IndexMetadata;
import com.example.mongo.db.index.efficiency.model.QueryShape;
import com.example.mongo.db.index.efficiency.model.SuggestionAction;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class IndexAdvisorService {

	private final CriteriaParserService criteriaParserService;
	private final MongoMetadataService mongoMetadataService;
	private final double redAlertSizeMb;

	public IndexAdvisorService(
		CriteriaParserService criteriaParserService,
		MongoMetadataService mongoMetadataService,
		@Value("${app.advisor.red-alert-size-mb:64}") double redAlertSizeMb
	) {
		this.criteriaParserService = criteriaParserService;
		this.mongoMetadataService = mongoMetadataService;
		this.redAlertSizeMb = redAlertSizeMb;
	}

	public IndexAdviceResult analyze(AnalysisRequest request) {
		QueryShape queryShape = criteriaParserService.parse(request);
		List<IndexMetadata> existingIndexes = mongoMetadataService.fetchIndexes(
			request.dataSource(),
			request.collectionName()
		);
		List<IndexField> recommendedIndex = buildRecommendedIndex(queryShape);

		List<String> matchedIndexes = existingIndexes.stream()
			.filter(index -> covers(index.fields(), recommendedIndex, queryShape))
			.map(IndexMetadata::name)
			.toList();

		List<String> editableIndexes = existingIndexes.stream()
			.filter(index -> isPrefix(index.fields(), recommendedIndex, queryShape) && !covers(index.fields(), recommendedIndex, queryShape))
			.map(IndexMetadata::name)
			.toList();

		List<String> redundantIndexes = existingIndexes.stream()
			.filter(index -> !"_id_".equals(index.name()))
			.filter(index -> isStrictPrefix(index.fields(), recommendedIndex, queryShape))
			.map(IndexMetadata::name)
			.toList();

		SuggestionAction action = !matchedIndexes.isEmpty()
			? SuggestionAction.NO_ACTION
			: !editableIndexes.isEmpty() ? SuggestionAction.EDIT_EXISTING : SuggestionAction.CREATE_NEW;

		return new IndexAdviceResult(
			action,
			queryShape,
			recommendedIndex,
			buildCreateIndexCommand(request.collectionName(), recommendedIndex),
			buildSummary(action, request, matchedIndexes, editableIndexes, recommendedIndex),
			buildCostBenefitAnalysis(request, recommendedIndex, existingIndexes, redundantIndexes),
			matchedIndexes,
			redundantIndexes,
			buildRedAlerts(existingIndexes),
			existingIndexes
		);
	}

	private List<IndexField> buildRecommendedIndex(QueryShape queryShape) {
		Map<String, IndexField> orderedFields = new LinkedHashMap<>();
		queryShape.equalityFields().forEach(field -> orderedFields.putIfAbsent(field.name(), field));
		queryShape.sortFields().forEach(field -> orderedFields.putIfAbsent(field.name(), field));
		queryShape.rangeFields().forEach(field -> orderedFields.putIfAbsent(field.name(), field));
		return List.copyOf(orderedFields.values());
	}

	private boolean covers(List<IndexField> existingFields, List<IndexField> recommendedFields, QueryShape queryShape) {
		if (existingFields.size() < recommendedFields.size()) {
			return false;
		}

		int equalityFieldCount = queryShape.equalityFields().size();
		int sortFieldCount = queryShape.sortFields().size();

		for (int index = 0; index < recommendedFields.size(); index++) {
			IndexField existing = existingFields.get(index);
			IndexField recommended = recommendedFields.get(index);
			if (!existing.name().equals(recommended.name())) {
				return false;
			}
			boolean inSortSection = index >= equalityFieldCount && index < (equalityFieldCount + sortFieldCount);
			if (inSortSection && existing.direction() != recommended.direction()) {
				return false;
			}
		}
		return !recommendedFields.isEmpty();
	}

	private boolean isPrefix(List<IndexField> existingFields, List<IndexField> recommendedFields, QueryShape queryShape) {
		if (existingFields.size() >= recommendedFields.size()) {
			return false;
		}

		int equalityFieldCount = queryShape.equalityFields().size();
		int sortFieldCount = queryShape.sortFields().size();

		for (int index = 0; index < existingFields.size(); index++) {
			IndexField existing = existingFields.get(index);
			IndexField recommended = recommendedFields.get(index);
			if (!existing.name().equals(recommended.name())) {
				return false;
			}
			boolean inSortSection = index >= equalityFieldCount && index < (equalityFieldCount + sortFieldCount);
			if (inSortSection && existing.direction() != recommended.direction()) {
				return false;
			}
		}
		return !existingFields.isEmpty() && !recommendedFields.isEmpty();
	}

	private boolean isStrictPrefix(List<IndexField> existingFields, List<IndexField> recommendedFields, QueryShape queryShape) {
		return isPrefix(existingFields, recommendedFields, queryShape);
	}

	private String buildCreateIndexCommand(String collectionName, List<IndexField> recommendedIndex) {
		if (recommendedIndex.isEmpty()) {
			return "No confident createIndex suggestion could be generated.";
		}

		StringJoiner keys = new StringJoiner(", ", "{ ", " }");
		StringJoiner nameJoiner = new StringJoiner("_", "idx_", "");
		for (IndexField field : recommendedIndex) {
			keys.add("\"" + field.name() + "\": " + field.direction());
			nameJoiner.add(field.name().replace('.', '_'));
		}

		return "db." + collectionName + ".createIndex(" + keys + ", { background: true, name: \"" + nameJoiner + "\" })";
	}

	private String buildSummary(
		SuggestionAction action,
		AnalysisRequest request,
		List<String> matchedIndexes,
		List<String> editableIndexes,
		List<IndexField> recommendedIndex
	) {
		return switch (action) {
			case NO_ACTION ->
				"Existing indexes already cover this "
					+ request.expectedFrequency().name().toLowerCase()
					+ "-frequency query. Matching indexes: "
					+ String.join(", ", matchedIndexes)
					+ ".";
			case EDIT_EXISTING ->
				"Extend an existing prefix index (" + String.join(", ", editableIndexes) + ") into the ESR-aligned compound index "
					+ formatIndex(recommendedIndex)
					+ ".";
			case CREATE_NEW ->
				"Create a new ESR-aligned index " + formatIndex(recommendedIndex) + " for this "
					+ request.expectedFrequency().name().toLowerCase()
					+ "-frequency query.";
		};
	}

	private String buildCostBenefitAnalysis(
		AnalysisRequest request,
		List<IndexField> recommendedIndex,
		List<IndexMetadata> existingIndexes,
		List<String> redundantIndexes
	) {
		double benefitScore = recommendedIndex.size() * request.expectedFrequency().weight();
		double writeCostScore = existingIndexes.size() + (recommendedIndex.size() * 0.75);

		StringBuilder analysis = new StringBuilder();
		analysis.append("Estimated read benefit score: ")
			.append(String.format("%.1f", benefitScore))
			.append(". Estimated write amplification score: ")
			.append(String.format("%.1f", writeCostScore))
			.append(". ");

		if (!redundantIndexes.isEmpty()) {
			analysis.append("Prefix overlap detected. Consider retiring: ")
				.append(String.join(", ", redundantIndexes))
				.append(". ");
		}

		if (request.expectedFrequency().weight() >= 3.0) {
			analysis.append("High expected frequency makes the read-optimization payoff stronger.");
		} else {
			analysis.append("Validate actual usage before creating extra indexes on a lower-frequency path.");
		}
		return analysis.toString();
	}

	private List<String> buildRedAlerts(List<IndexMetadata> existingIndexes) {
		List<String> redAlerts = new ArrayList<>();
		for (IndexMetadata index : existingIndexes) {
			if (!"_id_".equals(index.name()) && index.usageCount() == 0) {
				redAlerts.add("Index " + index.name() + " has zero recorded usage.");
			}
			if (index.sizeMb() >= redAlertSizeMb) {
				redAlerts.add(
					"Index " + index.name() + " uses " + String.format("%.1f", index.sizeMb()) + " MB, above the alert threshold."
				);
			}
		}
		return redAlerts;
	}

	private String formatIndex(List<IndexField> fields) {
		StringJoiner joiner = new StringJoiner(", ", "[", "]");
		for (IndexField field : fields) {
			joiner.add(field.name() + " " + field.directionLabel());
		}
		return joiner.toString();
	}
}
