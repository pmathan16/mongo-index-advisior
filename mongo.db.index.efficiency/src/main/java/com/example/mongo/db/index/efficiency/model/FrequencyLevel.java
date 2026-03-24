package com.example.mongo.db.index.efficiency.model;

public enum FrequencyLevel {
	LOW,
	MEDIUM,
	HIGH;

	public double weight() {
		return switch (this) {
			case LOW -> 1.0;
			case MEDIUM -> 2.0;
			case HIGH -> 3.5;
		};
	}
}
