export function normalizeBookingPhone(value: string): string | null {
  const phone = value.trim();
  if (!/^(?:0|\+84)[0-9]{9}$/.test(phone)) return null;
  return phone.replace(/^\+84/, "0");
}
