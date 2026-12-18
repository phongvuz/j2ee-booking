import { z } from "zod";
import { ApiError } from "@/lib/api-client";
import { isSameOriginRequest } from "@/lib/request-origin";
import { apiSession } from "@/lib/session";
import { spring, springError, type Service } from "@/lib/spring";

const requestSchema = z.object({
  operation: z.string().max(40), ids: z.array(z.union([z.string(), z.number()])).max(3).optional(),
  fields: z.record(z.string(), z.string().max(500)).default({}),
});
const numberId = /^(?:[1-9][0-9]{0,14})$/;
const paymentMethod = z.enum(["CASH", "BANK_TRANSFER"]);
const phone = z.string().trim().regex(/^(0|\+84)[0-9]{9}$/);
const name = z.string().trim().min(1).max(150);
const core = "/api/v1/orders";

export async function POST(request: Request) {
  try {
    const { operation, ids = [], fields } = parse(requestSchema, await request.json().catch(() => null), "Dữ liệu thao tác không đúng định dạng.");
    if (operation === "account-status" && !isSameOriginRequest(request)) {
      throw new ApiError("Nguồn yêu cầu không hợp lệ.", 403);
    }
    const { token } = await apiSession(operation === "role" || operation === "account-status" ? ["ADMIN"] : ["ADMIN", "STAFF"]);
    const [order, ticket, cancellation] = ids.map(String);
    const id = (value: string | undefined) => {
      if (!value || !numberId.test(value)) throw new ApiError("Mã bản ghi không hợp lệ.", 400);
      return value;
    };
    const method = () => parse(paymentMethod, fields.method, "Vui lòng chọn Tiền mặt hoặc Chuyển khoản.");
    const customerName = () => parse(name, fields.customerName, "Tên hành khách phải có từ 1 đến 150 ký tự.");
    const customerPhone = () => parse(phone, fields.customerPhone, "Số điện thoại phải bắt đầu bằng 0 hoặc +84, theo sau là 9 chữ số.");
    let service: Service = "booking";
    let path: string;
    let verb = "POST";
    let data: unknown;
    switch (operation) {
      case "role":
        service = "auth";
        path = `/api/admin/users/${id(order)}/role`;
        verb = "PATCH";
        data = { role: parse(z.enum(["CLIENT", "STAFF"]), fields.role, "Vui lòng chọn quyền Khách hàng hoặc Nhân viên bán vé.") };
        break;
      case "account-status":
        service = "auth";
        path = `/api/admin/users/${id(order)}/status`;
        verb = "PATCH";
        data = { status: parse(z.enum(["ACTIVE", "BLOCKED"]), fields.status, "Trạng thái tài khoản không hợp lệ.") };
        break;
      case "counter-create":
        path = `${core}/counter`;
        data = {
          order: {
            tripId: Number(parse(z.string().regex(numberId), fields.tripId, "ID chuyến phải là số nguyên dương, tối đa 15 chữ số.")),
            customerName: customerName(), customerPhone: customerPhone(),
            customerEmail: fields.email ? parse(z.email().max(254), fields.email.trim(), "Email nhận vé không hợp lệ hoặc dài quá 254 ký tự.") : undefined,
            seats: parse(z.array(z.string().regex(/^[12][ABC][1-9][0-9]?$/)).min(1).max(5), fields.seats?.trim().toUpperCase().split(/[\s,]+/),
              "Nhập từ 1 đến 5 mã ghế đúng định dạng, ví dụ 1A1, 1B1."),
          },
          paymentMethod: fields.method ? method() : undefined,
        };
        break;
      case "update-order":
        path = `${core}/${id(order)}`;
        verb = "PUT";
        data = { customerName: customerName(), customerPhone: customerPhone() };
        break;
      case "counter-pay":
        path = `${core}/${id(order)}/counter-payments`;
        data = { method: method() };
        break;
      case "cancel-order":
        verb = "DELETE";
        path = `${core}/${id(order)}`;
        break;
      case "cancel-ticket":
        verb = "DELETE";
        path = `${core}/${id(order)}/tickets/${id(ticket)}`;
        break;
      case "restore-ticket":
        path = `${core}/${id(order)}/tickets/${id(ticket)}/restore`;
        break;
      case "refund-ticket":
        if (fields.confirmed !== "on") throw new ApiError("Cần xác nhận tiền đã hoàn.", 400);
        verb = "PUT";
        path = `${core}/${id(order)}/tickets/${id(ticket)}/refunds/${id(cancellation)}`;
        data = { method: method(), actuallyRefunded: true };
        break;
      case "refund-review":
        if (fields.confirmed !== "on") throw new ApiError("Cần xác nhận tiền đã hoàn.", 400);
        verb = "PUT";
        path = `/api/v1/payments/review/${parse(z.string().regex(/^VNP-[1-9][0-9]{0,14}$/), order, "Mã giao dịch VNPay không hợp lệ.")}/refund`;
        data = { reference: parse(z.string().trim().min(1).max(120), fields.reference, "Mã chứng từ hoàn tiền phải có từ 1 đến 120 ký tự."), actuallyRefunded: true };
        break;
      default: throw new ApiError("Không tìm thấy thao tác.", 404);
    }
    await spring(service, path, { method: verb, body: data ? JSON.stringify(data) : undefined }, token);
    return Response.json({ success: true });
  } catch (error) { return springError(error); }
}

function parse<T>(schema: z.ZodType<T>, value: unknown, message: string) {
  const result = schema.safeParse(value);
  if (!result.success) throw new ApiError(message, 400);
  return result.data;
}
