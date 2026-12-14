import { parseVietnamDateTime } from "@/lib/trip-search";
import { z } from "zod";
import { tripStatuses } from "@/lib/trip-status";

export const tripSchema = z.object({
  status: z.enum(tripStatuses, "Trạng thái chuyến không hợp lệ.").default("DRAFT"),
  driverId: z.string().trim().max(191, "Mã tài xế không hợp lệ.").nullish().transform((value) => value || null),
  endsAt: z.string().nullish().transform((value) => value || null).refine((value) => !value || !Number.isNaN(parseVietnamDateTime(value).getTime()), "Giờ kết thúc không hợp lệ"),
  from: z
    .string()
    .trim()
    .min(2, "Điểm khởi hành phải có ít nhất 2 ký tự.").max(100, "Điểm khởi hành không quá 100 ký tự."),
  to: z
    .string()
    .trim()
    .min(2, "Điểm đến phải có ít nhất 2 ký tự.").max(100, "Điểm đến không quá 100 ký tự."),
  time: z
    .string()
    .min(1, "Vui lòng chọn thời gian xuất bến")
    .refine((value) => !Number.isNaN(parseVietnamDateTime(value).getTime()), "Thời gian không hợp lệ"),
  price: z.coerce
    .number("Giá vé phải là số.")
    .int("Giá vé phải là số nguyên đồng")
    .min(10000, "Giá vé tối thiểu 10.000 đ")
    .max(10000000, "Giá vé không hợp lệ"),
  busId: z.string().trim().min(1, "Vui lòng chọn xe cho chuyến").max(191, "Mã xe không hợp lệ."),
}).refine((data) => data.from.toLocaleLowerCase("vi") !== data.to.toLocaleLowerCase("vi"), { message: "Điểm đi và điểm đến phải khác nhau.", path: ["to"] });

export type TripFormValues = z.infer<typeof tripSchema>;
