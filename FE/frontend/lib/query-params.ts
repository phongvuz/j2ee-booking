export function readOption<T extends string>(value: string | null, allowed: readonly T[], fallback: T): T {
  return allowed.find((option) => option === value) ?? fallback;
}

export function positiveInteger(value: unknown, fallback: number, maximum = Number.MAX_SAFE_INTEGER): number {
  const number = Number(value);
  return Number.isSafeInteger(number) && number > 0 ? Math.min(number, maximum) : fallback;
}

export const tablePageSizes = ["10", "12", "20", "50"] as const;

export function tablePageSize(value: string | string[] | undefined): number {
  return Number(readOption(typeof value === "string" ? value : null, tablePageSizes, "20"));
}
