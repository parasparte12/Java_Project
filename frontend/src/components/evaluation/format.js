/** 0.875 -> "88%", null -> "-" */
export function formatPercent(value) {
  return value == null ? "-" : `${Math.round(value * 100)}%`;
}

/** 0.4567 with 3 digits -> "0.457", null -> "-" */
export function formatDecimal(value, digits) {
  return value == null ? "-" : value.toFixed(digits);
}
