import { randomUUID } from "node:crypto";
import type { SpringPage } from "@/lib/spring";
import { spring } from "@/lib/spring";
import { ApiError, buildQuery } from "@/lib/api-client";
import { formatVietnamDateTime, getDepartureDayRange, parseVietnamDateTime } from "@/lib/trip-search";
import type { TripStats } from "@/types/trip";
import type { EmployeeAssignedTrip } from "@/types/employee";
import { z } from "zod";

type SpringBus = { id: number; busCode: string; plateNumber: string; type: string; seatCount: number; status: string; createdAt?: string | null };
type SpringEmployee = { id: number; msnv: string; name: string; role: string; status: string };
type SpringTrip = {
  id: number; tripCode: string; bus: SpringBus; departure: string; destination: string;
  departureDate: string; departureTime: string; price: number; emptySeats: number; status: string;
  driverId: number | null; endsAt: string | null;
};

const busStatus = { ACTIVE: "Đang hoạt động", MAINTENANCE: "Bảo dưỡng", INACTIVE: "Ngừng hoạt động" };
const employeeStatus = { WORKING: "Đang làm việc", ON_LEAVE: "Nghỉ phép", RESIGNED: "Đã nghỉ việc" };
const label = (labels: Record<string, string>, key: string) => labels[key] ?? key;
const statusCode = (labels: Record<string, string>, value: unknown) =>
  Object.keys(labels).find((key) => labels[key] === value) ?? value;
const key = (prefix: string) => `${prefix}-${randomUUID().replaceAll("-", "").slice(0, 14).toUpperCase()}`;
const validId = (id: string | undefined) => id && /^[1-9][0-9]{0,17}$/.test(id);

const busCard = (bus: SpringBus) => ({ id: String(bus.id), busCode: bus.busCode, plate: bus.plateNumber, type: bus.type,
  capacity: bus.seatCount, status: label(busStatus, bus.status) });
const employeeCard = (employee: SpringEmployee) => ({ ...employee, id: String(employee.id), status: label(employeeStatus, employee.status) });
const payload = (method: string, body?: unknown): RequestInit => ({ method, body: body === undefined ? undefined : JSON.stringify(body) });

function pagination<T>(page: SpringPage<T>) {
  return { page: page.page + 1, limit: page.size, total: page.totalElements, totalPages: page.totalPages };
}

function paging(query: URLSearchParams) {
  const page = Number(query.get("page") || 1), size = Number(query.get("limit") || 20);
  if (!Number.isInteger(page) || page < 1 || page > 100000 || !Number.isInteger(size) || size < 1 || size > 100) {
    throw new ApiError("Phân trang không hợp lệ.", 400);
  }
  return { page: page - 1, size };
}

const busInput = z.object({ plate: z.string().trim().min(1).max(20), type: z.string().trim().min(1).max(100),
  capacity: z.number().int().min(1).max(60), status: z.enum(["Đang hoạt động", "Bảo dưỡng", "Ngừng hoạt động"]) });
const employeeInput = z.object({
  name: z.string().trim().min(1).max(150), phone: z.string().trim().min(1).max(20), role: z.string().trim().min(1).max(50),
  email: z.string().max(254).optional(), department: z.string().max(100).optional(), identityCard: z.string().max(40).optional(),
  address: z.string().max(300).optional(), startDate: z.iso.date().optional(),
  status: z.enum(["Đang làm việc", "Nghỉ phép", "Đã nghỉ việc"]).optional(),
});
const tripInput = z.object({
  from: z.string().trim().min(1).max(100), to: z.string().trim().min(1).max(100), time: z.string({ error: "Giờ xuất bến không hợp lệ." }),
  busId: z.string().regex(/^[1-9][0-9]{0,14}$/), driverId: z.string().regex(/^[1-9][0-9]{0,14}$/).nullish(),
  endsAt: z.string().nullish(), price: z.number().int().positive().max(10000000),
  status: z.enum(["DRAFT", "OPEN", "DEPARTED", "COMPLETED", "CANCELLING", "CANCELLED"]),
});

const fieldErrors: Record<string, string> = {
  plate: "Biển số xe phải có từ 1 đến 20 ký tự.", type: "Loại xe phải có từ 1 đến 100 ký tự.",
  capacity: "Số ghế phải là số nguyên từ 1 đến 60.", status: "Trạng thái không hợp lệ.",
  name: "Họ tên nhân viên phải có từ 1 đến 150 ký tự.", phone: "Số điện thoại nhân viên phải có từ 1 đến 20 ký tự.",
  role: "Chức vụ phải có từ 1 đến 50 ký tự.", email: "Email không quá 254 ký tự.",
  department: "Phòng ban không quá 100 ký tự.", identityCard: "Số CCCD/CMND không quá 40 ký tự.",
  address: "Địa chỉ không quá 300 ký tự.", startDate: "Ngày bắt đầu làm việc không hợp lệ.",
  from: "Điểm khởi hành phải có từ 1 đến 100 ký tự.", to: "Điểm đến phải có từ 1 đến 100 ký tự.",
  busId: "Vui lòng chọn xe hợp lệ cho chuyến.", driverId: "Mã tài xế không hợp lệ.",
  endsAt: "Giờ kết thúc không hợp lệ.", price: "Giá vé phải là số nguyên dương, tối đa 10.000.000 đồng.",
};

async function read<T>(request: Request, schema: z.ZodType<T>) {
  const input = schema.safeParse(await request.json().catch(() => null), {
    error: (issue) => fieldErrors[String(issue.path?.[0])] ?? "Dữ liệu gửi lên không đúng định dạng.",
  });
  if (!input.success) throw new ApiError(input.error.issues[0]?.message || "Dữ liệu không hợp lệ.", 400);
  return input.data;
}

export async function manageBuses(request: Request, query: URLSearchParams, path: string[], token: string) {
  const [id, operation] = path;
  const { method } = request;
  if (method === "GET" && !id) {
    if (query.get("selectable") === "true") {
      const buses = await options<SpringBus>("trip", "/api/buses?status=ACTIVE", token);
      return { data: buses.map(busCard) };
    }
    const [page, stats] = await Promise.all([
      spring<SpringPage<SpringBus>>("trip", `/api/buses?${buildQuery({ ...paging(query), type: query.get("type"),
        search: query.get("search"), status: statusCode(busStatus, query.get("status")) })}`, {}, token),
      spring<{ activeBuses: number; maintenanceBuses: number; inactiveBuses: number }>("trip", "/api/buses/stats", {}, token),
    ]);
    const { activeBuses: active, maintenanceBuses: maintenance, inactiveBuses: inactive } = stats;
    return { data: page.content.map(busCard), pagination: pagination(page), stats: { active, maintenance, inactive, total: active + maintenance + inactive } };
  }
  if (!id && method === "POST" || validId(id) && !operation && method === "PUT") {
    const fields = await read(request, busInput);
    const existing = id && await spring<SpringBus>("trip", `/api/buses/${id}`, {}, token);
    const bus = await spring<SpringBus>("trip", id ? `/api/buses/${id}` : "/api/buses", payload(method, {
      busCode: existing ? existing.busCode : key("BUS"), plateNumber: fields.plate, type: fields.type,
      seatCount: fields.capacity, status: statusCode(busStatus, fields.status),
    }), token);
    return { data: busCard(bus) };
  }
  if (validId(id) && operation === "status" && method === "PATCH") {
    const { status } = await read(request, busInput.pick({ status: true }));
    const bus = await spring<SpringBus>("trip", `/api/buses/${id}/status`, payload("PATCH", { status: statusCode(busStatus, status) }), token);
    return { data: busCard(bus) };
  }
  if (validId(id) && !operation && method === "DELETE") {
    await spring("trip", `/api/buses/${id}`, payload("DELETE"), token);
    return {};
  }
  throw new ApiError("Không tìm thấy API xe.", 404);
}

export async function manageEmployees(request: Request, query: URLSearchParams, path: string[], token: string) {
  const [id, operation] = path;
  const { method } = request;
  if (method === "GET" && operation === "trips") {
    if (!validId(id)) throw new ApiError("Mã nhân viên không hợp lệ.", 400);
    const page = await spring<SpringPage<EmployeeAssignedTrip>>("trip", `/api/trips/assignments?${buildQuery({
      driverId: id, ...paging(query),
    })}`, {}, token);
    return { data: page.content, pagination: pagination(page) };
  }
  if (method === "GET" && !id) {
    const [page, stats] = await Promise.all([
      spring<SpringPage<SpringEmployee>>("employee", `/employees/search?${buildQuery({ ...paging(query), role: query.get("role"),
        department: query.get("department"), search: query.get("search"), status: statusCode(employeeStatus, query.get("status")) })}`, {}, token),
      spring<{ total: number; working: number; onLeave: number; drivers: number }>("employee", "/employees/stats", {}, token),
    ]);
    return { data: page.content.map(employeeCard), pagination: pagination(page), stats: { ...stats, active: stats.working } };
  }
  if (!id && method === "POST" || validId(id) && !operation && method === "PUT") {
    const fields = await read(request, employeeInput);
    const existing = id && await spring<{ data: SpringEmployee }>("employee", `/employees/${id}`, {}, token);
    const response = await spring<{ data: SpringEmployee }>("employee", id ? `/employees/${id}` : "/employees",
      payload(method, { ...fields, status: statusCode(employeeStatus, fields.status), msnv: existing ? existing.data.msnv : key("EMP") }), token);
    return { data: employeeCard(response.data) };
  }
  if (validId(id) && operation === "status" && method === "PATCH") {
    const { status } = await read(request, z.object({ status: z.enum(["Đang làm việc", "Nghỉ phép", "Đã nghỉ việc"]) }));
    if (status === "Đã nghỉ việc") {
      await spring("employee", `/employees/${id}`, payload("DELETE"), token);
      const existing = await spring<{ data: SpringEmployee }>("employee", `/employees/${id}`, {}, token);
      return { data: employeeCard(existing.data) };
    }
    const response = await spring<{ data: SpringEmployee }>("employee", `/employees/${id}/status`, payload("PATCH", { status: statusCode(employeeStatus, status) }), token);
    return { data: employeeCard(response.data) };
  }
  if (validId(id) && !operation && method === "DELETE") {
    await spring("employee", `/employees/${id}`, payload("DELETE"), token);
    return {};
  }
  throw new ApiError("Không tìm thấy API nhân sự.", 404);
}

async function options<T>(service: "trip" | "employee", path: string, token: string) {
  const join = path.includes("?") ? "&" : "?";
  const fetchPage = (page: number) => spring<SpringPage<T>>(service, `${path}${join}page=${page}&size=100`, {}, token);
  const first = await fetchPage(0);
  const values = [...first.content];
  for (let page = 1; page < first.totalPages; page++) values.push(...(await fetchPage(page)).content);
  return values;
}

export async function tripLocations(token: string) {
  const locations = await spring<string[]>("trip", "/api/trips/locations", {}, token);
  return { data: [...new Set([...locations, "SGN", "DLT", "HAN", "NHA", "DAD", "VT", "CTH"])] };
}

export async function manageTrips(request: Request, query: URLSearchParams, path: string[], token: string) {
  const [id] = path;
  const { method } = request;
  if (method === "GET" && id === "locations") return tripLocations(token);
  if (method === "GET" && !id) {
    const date = query.get("date") ?? "";
    const [page, staff, stats] = await Promise.all([
      spring<SpringPage<SpringTrip>>("trip", `/api/trips?${buildQuery({ ...paging(query),
        departure: query.get("from"), destination: query.get("to"), keyword: query.get("search")?.slice(0, 100), departureDate: getDepartureDayRange(date) ? date : null })}`, {}, token),
      spring<{ data: SpringEmployee[] }>("employee", "/employees", {}, token),
      spring<TripStats>("trip", "/api/trips/stats", {}, token),
    ]);
    const drivers = new Map(staff.data.map((employee) => [employee.id, employee.name]));
    return { pagination: pagination(page), stats, data: page.content.map((trip) => ({
      id: trip.id, tripCode: trip.tripCode, busId: String(trip.bus.id), bus: busCard(trip.bus),
      from: trip.departure, to: trip.destination, time: `${trip.departureDate}T${trip.departureTime}+07:00`,
      endsAt: trip.endsAt, status: trip.status, driverId: trip.driverId ? String(trip.driverId) : null,
      busPlate: trip.bus.plateNumber, driverName: drivers.get(trip.driverId ?? 0) ?? "—",
      price: trip.price, availableSeats: trip.emptySeats, totalSeats: trip.bus.seatCount,
      bookedSeatsCount: trip.bus.seatCount - trip.emptySeats, occupancyRate: (trip.bus.seatCount - trip.emptySeats) * 100 / trip.bus.seatCount,
    })) };
  }
  if (!id && method === "POST" || validId(id) && method === "PUT") {
    const item = await read(request, tripInput);
    const time = parseVietnamDateTime(item.time);
    const endsAt = item.endsAt ? parseVietnamDateTime(item.endsAt) : null;
    if (Number.isNaN(time.getTime())) throw new ApiError("Giờ xuất bến không hợp lệ.", 400);
    if (endsAt && Number.isNaN(endsAt.getTime())) throw new ApiError("Giờ kết thúc không hợp lệ.", 400);
    const [departureDate, departureTime] = formatVietnamDateTime(time, "second").split("T");
    const departureFraction = item.time.match(/\.\d+/)?.[0] ?? "";
    const existing = id && await spring<SpringTrip>("trip", `/api/trips/${id}`, {}, token);
    await spring("trip", id ? `/api/trips/${id}` : "/api/trips", payload(method, {
      tripCode: existing ? existing.tripCode : key("TRIP"), busId: Number(item.busId),
      departure: item.from, destination: item.to, departureDate, departureTime: departureTime + departureFraction,
      price: item.price, status: item.status, driverId: item.driverId ? Number(item.driverId) : undefined, endsAt: endsAt?.toISOString(),
    }), token);
    return {};
  }
  if (validId(id) && method === "DELETE") {
    await spring("trip", `/api/trips/${id}`, payload("DELETE"), token);
    return {};
  }
  throw new ApiError("Không tìm thấy API chuyến.", 404);
}

export async function dispatchOptions(query: URLSearchParams, token: string) {
  const start = parseVietnamDateTime(query.get("time") ?? ""), end = parseVietnamDateTime(query.get("endsAt") ?? "");
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    const staff = await spring<{ data: SpringEmployee[] }>("employee", "/employees", {}, token);
    return { buses: [], drivers: staff.data.filter((employee) => /^(tài xế|driver)$/i.test(employee.role) && employee.status === "WORKING")
      .map((employee) => ({ id: String(employee.id), name: employee.name, status: "WORKING", available: true })) };
  }
  const drivers = await spring<{ driverId: number; name: string; available: boolean; reason: string | null }[]>("trip",
    `/api/trips/drivers?${buildQuery({ startsAt: start.toISOString(), endsAt: end.toISOString(), excludeTripId: query.get("excludeTripId"), departing: query.get("departing") === "true" })}`, {}, token);
  return { buses: [], drivers: drivers.map((driver) => ({ ...driver, id: String(driver.driverId), status: driver.available ? "WORKING" : "UNAVAILABLE" })) };
}
