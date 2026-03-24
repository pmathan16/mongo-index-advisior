package com.example.mongo.db.index.efficiency.controller;

import com.example.mongo.db.index.efficiency.model.AnalysisRequest;
import com.example.mongo.db.index.efficiency.service.IndexAdvisorService;
import com.example.mongo.db.index.efficiency.service.MongoMetadataService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/index-advisor")
public class IndexAdvisorController {

	private final MongoMetadataService mongoMetadataService;
	private final IndexAdvisorService indexAdvisorService;

	public IndexAdvisorController(
		MongoMetadataService mongoMetadataService,
		IndexAdvisorService indexAdvisorService
	) {
		this.mongoMetadataService = mongoMetadataService;
		this.indexAdvisorService = indexAdvisorService;
	}

	@GetMapping("/sources")
	public ResponseEntity<?> sources() {
		return ResponseEntity.ok(mongoMetadataService.listSources());
	}

	@GetMapping("/{source}/collections")
	public ResponseEntity<?> collections(@PathVariable String source) {
		try {
			return ResponseEntity.ok(mongoMetadataService.listCollections(source));
		} catch (RuntimeException exception) {
			return error(exception, HttpStatus.BAD_REQUEST);
		}
	}

	@PostMapping("/analyze")
	public ResponseEntity<?> analyze(@Valid @RequestBody AnalysisRequest request) {
		try {
			return ResponseEntity.ok(indexAdvisorService.analyze(request));
		} catch (RuntimeException exception) {
			return error(exception, HttpStatus.BAD_REQUEST);
		}
	}

	private ResponseEntity<Map<String, String>> error(RuntimeException exception, HttpStatus status) {
		return ResponseEntity.status(status).body(Map.of("error", exception.getMessage()));
	}
}
