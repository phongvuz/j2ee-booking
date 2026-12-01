const dateFormatter = new Intl.DateTimeFormat("en-CA", {
  timeZone: "Asia/Ho_Chi_Minh",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
});

export function formatDepartureDate(time: Date | string): string {
  const parts = Object.fromEntries(dateFormatter.formatToParts(new Date(time)).map(({ type, value }) => [type, value]));
  return `${parts.year.padStart(4, "0")}-${parts.month}-${parts.day}`;
}

// Ngày đi tính theo giờ Việt Nam, kể cả khi server chạy ở múi giờ khác.
export function getDepartureDayRange(date: string) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) return null;
  const start = new Date(`${date}T00:00:00+07:00`);
  if (Number.isNaN(start.getTime()) || formatDepartureDate(start) !== date) return null;
  const end = new Date(start.getTime() + 24 * 60 * 60 * 1000);
  return { gte: start, lt: end };
}

export function formatVietnamDateTime(time: Date | string, precision: "minute" | "second" = "minute"): string {
  const date = new Date(time);
  // datetime-local không có múi giờ: chuyển sang giờ Việt Nam trước khi hiển thị.
  const local = new Date(date.getTime() + 7 * 60 * 60 * 1000).toISOString().split(".")[0];
  return precision === "minute" ? local.slice(0, -3) : local;
}

export function parseVietnamDateTime(value: Date | string): Date {
  if (value instanceof Date) return value;
  const match = /^(\d{4}-\d{2}-\d{2})T((?:[01]\d|2[0-3]):[0-5]\d(?::[0-5]\d(?:\.\d{1,9})?)?)(Z|[+-]\d{2}:\d{2})?$/.exec(value);
  if (!match || !getDepartureDayRange(match[1])) return new Date(NaN);
  const [, date, time, zone = "+07:00"] = match;
  return new Date(`${date}T${time}${zone}`);
}

export function getVietnamMonthStart(time: Date, offset = 0): Date {
  const [year, month] = formatDepartureDate(time).split("-").map(Number);
  const first = new Date(Date.UTC(year, month - 1 + offset, 1));
  return new Date(first.getTime() - 7 * 60 * 60 * 1000);
}
