package com.example.mongo.db.index.efficiency.model;

public record IndexField(String name, int direction) {

	public String directionLabel() {
		return direction >= 0 ? "ASC" : "DESC";
	}
}
