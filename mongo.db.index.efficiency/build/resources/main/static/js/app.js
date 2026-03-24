const dataSourceSelect = document.getElementById("dataSource");
const collectionSelect = document.getElementById("collectionName");
const refreshCollectionsButton = document.getElementById("refreshCollections");
const form = document.getElementById("advisor-form");
const submitButton = document.getElementById("submitButton");
const resultsBox = document.getElementById("results");
const errorBox = document.getElementById("errorBox");
const statusPill = document.getElementById("statusPill");

const actionText = document.getElementById("actionText");
const recommendedIndex = document.getElementById("recommendedIndex");
const createIndexCommand = document.getElementById("createIndexCommand");
const summaryText = document.getElementById("summaryText");
const costBenefitText = document.getElementById("costBenefitText");
const parsedShapeList = document.getElementById("parsedShapeList");
const redundantList = document.getElementById("redundantList");
const redAlertsList = document.getElementById("redAlertsList");
const indexTableBody = document.getElementById("indexTableBody");

document.addEventListener("DOMContentLoaded", async () => {
	await loadSources();
	form.addEventListener("submit", handleSubmit);
	refreshCollectionsButton.addEventListener("click", () => loadCollections(dataSourceSelect.value));
	dataSourceSelect.addEventListener("change", () => loadCollections(dataSourceSelect.value));
});

async function loadSources() {
	try {
		const response = await fetch("/api/index-advisor/sources");
		const sources = await response.json();
		dataSourceSelect.innerHTML = sources
			.map(source => `<option value="${source}">${source}</option>`)
			.join("");
		await loadCollections(dataSourceSelect.value);
	} catch (error) {
		showError(`Unable to load data sources: ${error.message}`);
	}
}

async function loadCollections(source) {
	if (!source) {
		return;
	}

	try {
		const response = await fetch(`/api/index-advisor/${source}/collections`);
		const payload = await response.json();
		if (!response.ok) {
			throw new Error(payload.error || "Failed to load collections");
		}

		collectionSelect.innerHTML = payload.length
			? payload.map(name => `<option value="${name}">${name}</option>`).join("")
			: '<option value="">No collections found</option>';
	} catch (error) {
		collectionSelect.innerHTML = '<option value="">Unavailable</option>';
		showError(`Unable to load collections: ${error.message}`);
	}
}

async function handleSubmit(event) {
	event.preventDefault();
	hideError();
	submitButton.disabled = true;
	statusPill.textContent = "Analyzing";
	statusPill.className = "pill muted";

	const payload = {
		dataSource: dataSourceSelect.value,
		collectionName: collectionSelect.value,
		criteria: document.getElementById("criteria").value,
		sortCriteria: document.getElementById("sortCriteria").value,
		rangeCriteria: document.getElementById("rangeCriteria").value,
		expectedFrequency: document.getElementById("expectedFrequency").value
	};

	try {
		const response = await fetch("/api/index-advisor/analyze", {
			method: "POST",
			headers: {
				"Content-Type": "application/json"
			},
			body: JSON.stringify(payload)
		});

		const result = await response.json();
		if (!response.ok) {
			throw new Error(result.error || "Analysis failed");
		}

		renderResult(result);
	} catch (error) {
		showError(error.message);
		statusPill.textContent = "Failed";
		statusPill.className = "pill muted";
	} finally {
		submitButton.disabled = false;
	}
}

function renderResult(result) {
	resultsBox.classList.remove("hidden");
	statusPill.textContent = result.action;
	statusPill.className = `pill ${result.action}`;

	actionText.textContent = result.action.replaceAll("_", " ");
	recommendedIndex.textContent = formatFields(result.recommendedIndex);
	createIndexCommand.textContent = result.recommendedCreateIndexCommand;
	summaryText.textContent = result.summary;
	costBenefitText.textContent = result.costBenefitAnalysis;

	renderList(parsedShapeList, [
		`Equality: ${formatFields(result.parsedQueryShape.equalityFields)}`,
		`Sort: ${formatFields(result.parsedQueryShape.sortFields)}`,
		`Range: ${formatFields(result.parsedQueryShape.rangeFields)}`,
		...result.parsedQueryShape.notes
	]);
	renderList(redundantList, result.redundantIndexes.length ? result.redundantIndexes : ["No redundant prefix indexes detected."]);
	renderList(redAlertsList, result.redAlerts.length ? result.redAlerts : ["No red alerts found for the current collection snapshot."]);

	indexTableBody.innerHTML = result.existingIndexes.map(index => `
		<tr>
			<td>${escapeHtml(index.name)}</td>
			<td>${escapeHtml(formatFields(index.fields))}</td>
			<td>${index.unique ? "Yes" : "No"}</td>
			<td>${index.usageCount}</td>
			<td>${index.sizeMb.toFixed(2)}</td>
		</tr>
	`).join("");
}

function renderList(element, values) {
	element.innerHTML = values.map(value => `<li>${escapeHtml(value)}</li>`).join("");
}

function formatFields(fields) {
	if (!fields || !fields.length) {
		return "None";
	}
	return fields.map(field => `${field.name} (${field.directionLabel || (field.direction >= 0 ? "ASC" : "DESC")})`).join(", ");
}

function showError(message) {
	errorBox.textContent = message;
	errorBox.classList.remove("hidden");
}

function hideError() {
	errorBox.classList.add("hidden");
	errorBox.textContent = "";
}

function escapeHtml(value) {
	return String(value)
		.replaceAll("&", "&amp;")
		.replaceAll("<", "&lt;")
		.replaceAll(">", "&gt;");
}
