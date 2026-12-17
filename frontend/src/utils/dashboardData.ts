export function extractArray(value: unknown): unknown[] {
  if (Array.isArray(value)) {
    return value;
  }

  if (typeof value !== "object" || value === null) {
    return [];
  }

  const object = value as Record<string, unknown>;

  const possibleKeys = [
    "data",
    "content",
    "items",
    "results",
    "resources",
    "departments",
    "statuses",
  ];

  for (const key of possibleKeys) {
    const nestedValue = object[key];

    if (Array.isArray(nestedValue)) {
      return nestedValue;
    }
  }

  return [];
}

export function getCollectionCount(value: unknown): number {
  return extractArray(value).length;
}

export function getErrorMessage(error: unknown): string {
  if (error instanceof Error) {
    return error.message;
  }

  return "An unexpected error occurred while loading dashboard data.";
}