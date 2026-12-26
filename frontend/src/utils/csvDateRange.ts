export function validateDateRange(
  startDate: string,
  endDate: string,
  maxDate: string,
): string | null {
  if (!startDate || !endDate) {
    return "Select both a start date and an end date.";
  }
  if (startDate > endDate) {
    return "End date cannot be earlier than start date.";
  }
  if (endDate > maxDate || startDate > maxDate) {
    return "Selected dates cannot be in the future.";
  }
  return null;
}

export function validateCsvDatesAgainstRange(
  csvText: string,
  startDate: string,
  endDate: string,
): { error: string | null; rowCount: number } {
  const lines = csvText
    .replace(/^\uFEFF/, "")
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter((l) => l.length > 0);

  if (lines.length < 2) {
    return {
      error: "CSV file must contain a header row and at least one data row.",
      rowCount: 0,
    };
  }

  const headers = lines[0].split(",").map((h) => h.trim());
  const dateIdx = headers.findIndex(
    (h) => h === "snapshotDate" || h === "observationDate",
  );
  if (dateIdx === -1) {
    return {
      error:
        "CSV header must include snapshotDate or observationDate to match the selected date range.",
      rowCount: lines.length - 1,
    };
  }

  const isoDateRe = /^\d{4}-\d{2}-\d{2}$/;
  for (let i = 1; i < lines.length; i++) {
    const cols = lines[i].split(",").map((c) => c.trim());
    const dateVal = cols[dateIdx] ?? "";
    if (!isoDateRe.test(dateVal)) {
      return {
        error: `Row ${i + 1}: invalid or missing date "${dateVal}". Expected YYYY-MM-DD.`,
        rowCount: lines.length - 1,
      };
    }
    if (dateVal < startDate || dateVal > endDate) {
      return {
        error: `Row ${i + 1}: date ${dateVal} falls outside the selected range (${startDate} to ${endDate}).`,
        rowCount: lines.length - 1,
      };
    }
  }

  return { error: null, rowCount: lines.length - 1 };
}
