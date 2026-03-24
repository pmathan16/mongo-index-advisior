package com.example.mongo.db.index.efficiency.service;

import com.example.mongo.db.index.efficiency.model.AnalysisRequest;
import com.example.mongo.db.index.efficiency.model.IndexField;
import com.example.mongo.db.index.efficiency.model.QueryShape;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bson.Document;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

@Service
public class CriteriaParserService {

	private static final Pattern SPRING_CRITERIA_PATTERN =
		Pattern.compile("\\.(?:where|and)\\(\"([^\"]+)\"\\)\\.(is|gt|gte|lt|lte|in|nin|ne)\\(");
	private static final Pattern FIELD_PATTERN = Pattern.compile("\"([^\"]+)\"");
	private static final Pattern SORT_ORDER_PATTERN =
		Pattern.compile("Sort\\.Order\\.(asc|desc)\\(\"([^\"]+)\"\\)", Pattern.CASE_INSENSITIVE);

	public QueryShape parse(AnalysisRequest request) {
		Map<String, IndexField> equalityFields = new LinkedHashMap<>();
		Map<String, IndexField> rangeFields = new LinkedHashMap<>();
		Map<String, IndexField> sortFields = new LinkedHashMap<>();
		List<String> notes = new ArrayList<>();

		parseCriteriaText(request.criteria(), equalityFields, rangeFields, notes);
		parseSortText(request.sortCriteria(), sortFields, notes);
		parseRangeText(request.rangeCriteria(), rangeFields, notes);

		if (equalityFields.isEmpty() && rangeFields.isEmpty()) {
			notes.add("No query fields could be parsed confidently. Review the criteria syntax.");
		}

		return new QueryShape(
			List.copyOf(equalityFields.values()),
			List.copyOf(sortFields.values()),
			List.copyOf(rangeFields.values()),
			List.copyOf(notes)
		);
	}

	private void parseCriteriaText(
		String criteria,
		Map<String, IndexField> equalityFields,
		Map<String, IndexField> rangeFields,
		List<String> notes
	) {
		if (!StringUtils.hasText(criteria)) {
			return;
		}

		boolean matchedSpringSyntax = false;
		Matcher matcher = SPRING_CRITERIA_PATTERN.matcher(criteria);
		while (matcher.find()) {
			matchedSpringSyntax = true;
			String field = matcher.group(1);
			String operator = matcher.group(2);
			if ("is".equals(operator)) {
				equalityFields.putIfAbsent(field, new IndexField(field, 1));
			} else {
				rangeFields.putIfAbsent(field, new IndexField(field, 1));
			}
		}

		if (matchedSpringSyntax) {
			return;
		}

		if (looksLikeJson(criteria)) {
			parseJsonCriteria(criteria, equalityFields, rangeFields, notes);
			return;
		}

		Matcher fieldMatcher = FIELD_PATTERN.matcher(criteria);
		while (fieldMatcher.find()) {
			String field = fieldMatcher.group(1);
			if (!field.isBlank()) {
				equalityFields.putIfAbsent(field, new IndexField(field, 1));
			}
		}
		notes.add("Criteria parser used a fallback field extractor. Verify the suggested field order.");
	}

	private void parseJsonCriteria(
		String criteria,
		Map<String, IndexField> equalityFields,
		Map<String, IndexField> rangeFields,
		List<String> notes
	) {
		try {
			Document document = Document.parse(criteria);
			for (Map.Entry<String, Object> entry : document.entrySet()) {
				if (entry.getValue() instanceof Document operatorDocument && containsRangeOperator(operatorDocument)) {
					rangeFields.putIfAbsent(entry.getKey(), new IndexField(entry.getKey(), 1));
				} else {
					equalityFields.putIfAbsent(entry.getKey(), new IndexField(entry.getKey(), 1));
				}
			}
		} catch (RuntimeException exception) {
			notes.add("Criteria JSON could not be parsed cleanly. Falling back to token extraction.");
			Matcher fieldMatcher = FIELD_PATTERN.matcher(criteria);
			while (fieldMatcher.find()) {
				equalityFields.putIfAbsent(fieldMatcher.group(1), new IndexField(fieldMatcher.group(1), 1));
			}
		}
	}

	private void parseSortText(String sortCriteria, Map<String, IndexField> sortFields, List<String> notes) {
		if (!StringUtils.hasText(sortCriteria)) {
			return;
		}

		Matcher matcher = SORT_ORDER_PATTERN.matcher(sortCriteria);
		boolean matched = false;
		while (matcher.find()) {
			matched = true;
			sortFields.putIfAbsent(
				matcher.group(2),
				new IndexField(matcher.group(2), "desc".equalsIgnoreCase(matcher.group(1)) ? -1 : 1)
			);
		}

		if (matched) {
			return;
		}

		if (looksLikeJson(sortCriteria)) {
			try {
				Document sortDocument = Document.parse(sortCriteria);
				for (Map.Entry<String, Object> entry : sortDocument.entrySet()) {
					int direction = normalizeDirection(entry.getValue());
					sortFields.putIfAbsent(entry.getKey(), new IndexField(entry.getKey(), direction));
				}
				return;
			} catch (RuntimeException exception) {
				notes.add("Sort JSON could not be parsed. Falling back to CSV parsing.");
			}
		}

		for (String token : sortCriteria.split(",")) {
			String trimmed = token.trim();
			if (trimmed.isEmpty()) {
				continue;
			}
			String[] parts = trimmed.split(":");
			String field = parts[0].trim();
			int direction = parts.length > 1 && "desc".equalsIgnoreCase(parts[1].trim()) ? -1 : 1;
			sortFields.putIfAbsent(field, new IndexField(field, direction));
		}
	}

	private void parseRangeText(String rangeCriteria, Map<String, IndexField> rangeFields, List<String> notes) {
		if (!StringUtils.hasText(rangeCriteria)) {
			return;
		}

		if (looksLikeJson(rangeCriteria)) {
			try {
				Document document = Document.parse(rangeCriteria);
				for (String key : document.keySet()) {
					rangeFields.putIfAbsent(key, new IndexField(key, 1));
				}
				return;
			} catch (RuntimeException exception) {
				notes.add("Range JSON could not be parsed. Falling back to CSV parsing.");
			}
		}

		for (String token : rangeCriteria.split(",")) {
			String field = token.trim();
			if (!field.isEmpty()) {
				rangeFields.putIfAbsent(field, new IndexField(field, 1));
			}
		}
	}

	private boolean containsRangeOperator(Document operatorDocument) {
		return operatorDocument.keySet().stream()
			.anyMatch(key -> key.matches("\\$(gt|gte|lt|lte|in|nin|ne)"));
	}

	private boolean looksLikeJson(String value) {
		return StringUtils.hasText(value) && value.trim().startsWith("{");
	}

	private int normalizeDirection(Object rawDirection) {
		if (rawDirection instanceof Number number) {
			return number.intValue() < 0 ? -1 : 1;
		}
		return "desc".equalsIgnoreCase(String.valueOf(rawDirection)) ? -1 : 1;
	}
}
