"use client";

import { FiArrowLeft, FiArrowRight } from "react-icons/fi";
import Link from "next/link";
import { useRouter } from "next/navigation";
import type { ReactNode } from "react";
import type { PaginationMeta } from "@/types";
import { buildQuery } from "@/lib/api-client";
import { tablePageSizes } from "@/lib/query-params";

type EmployeePaginationProps = {
  pagination: PaginationMeta;

  itemLabel?: string;
} & (
  | { onPageChange: (page: number) => void; onLimitChange: (limit: number) => void; route?: never }
  | { route: { pathname: string; filters?: Record<string, string | undefined> }; onPageChange?: never; onLimitChange?: never }
);

const arrowClass = "inline-flex items-center gap-1 rounded border border-gray-300 px-2.5 py-1.5 text-xs font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-40 disabled:cursor-not-allowed";

export function EmployeePagination({
  pagination,
  itemLabel = "nhân viên",
  route,
=======
  unit: string;
  onPageChange: (page: number) => void;
  onLimitChange: (limit: number) => void;
}

export function EmployeePagination({
  pagination,
  unit,

  onPageChange,
  onLimitChange,
}: EmployeePaginationProps) {
  const router = useRouter();
  const { page, limit, total, totalPages } = pagination;

  const offset = (page - 1) * limit;
  const start = offset < total ? offset + 1 : 0;
  const end = start ? Math.min(page * limit, total) : 0;

  function pageHref(target: number, size: number) {
    return `${route?.pathname}?${buildQuery({ ...route?.filters, page: target, limit: size })}`;
  }

  function pageControl(target: number, label: ReactNode, className: string, title: string, disabled = false) {
    const current = target === page ? "page" : undefined;
    return route && !disabled
      ? <Link key={title} href={pageHref(target, limit)} title={title} aria-current={current} className={className}>{label}</Link>
      : <button key={title} type="button" disabled={disabled} title={title} aria-current={current} className={className}
          onClick={() => onPageChange?.(target)}>{label}</button>;
  }

  // Generate page numbers to show
  function getPageNumbers() {
    const pages: (number | string)[] = [];
    const maxVisible = 5;

    if (totalPages <= maxVisible) {
      for (let pageNumber = 1; pageNumber <= totalPages; pageNumber++) {
        pages.push(pageNumber);
      }
    } else {
      if (page <= 3) {
        pages.push(1, 2, 3, 4, "...", totalPages);
      } else if (page >= totalPages - 2) {
        pages.push(1, "...", totalPages - 3, totalPages - 2, totalPages - 1, totalPages);
      } else {
        pages.push(1, "...", page - 1, page, page + 1, "...", totalPages);
      }
    }
    return pages;
  }

  return (
    <nav aria-label="Phân trang" className="p-4 border-t border-gray-200 bg-white flex flex-col sm:flex-row sm:flex-wrap items-center justify-between gap-4 text-sm text-gray-600">
      {/* Total records and page size selector */}
      <div className="flex items-center gap-3">
        <span>
          Hiển thị <span className="font-semibold text-gray-900">{start}</span> -{" "}
          <span className="font-semibold text-gray-900">{end}</span> trên{" "}
<<<<<<< HEAD
          <span className="font-semibold text-gray-900">{total}</span> {itemLabel}
=======
          <span className="font-semibold text-gray-900">{total}</span> {unit}
>>>>>>> van
        </span>

        <label className="flex items-center gap-1.5 pl-3 border-l border-gray-200">
          <span className="text-xs text-gray-500">Mỗi trang:</span>
          <select
            value={limit}
<<<<<<< HEAD
            onChange={(event) => {
              const size = Number(event.target.value);
              if (route) router.push(pageHref(1, size));
              else onLimitChange?.(size);
=======
            onChange={(e) => {
              onPageChange(1);
              onLimitChange(Number(e.target.value));
>>>>>>> van
            }}
            className="border border-gray-300 rounded px-2 py-1 text-xs text-gray-700 bg-white focus:outline-none focus:border-brand-primary cursor-pointer"
          >
            {tablePageSizes.map((size) => <option key={size} value={size}>{size}</option>)}
          </select>
        </label>
      </div>

      {/* Navigation Buttons */}
      <div className="flex flex-wrap items-center justify-center gap-1.5">
        {pageControl(Math.min(page - 1, Math.max(totalPages, 1)), <><FiArrowLeft aria-hidden="true" /> Trước</>, arrowClass, "Trang trước", page <= 1)}
        {getPageNumbers().map((p, idx) =>
          typeof p === "number" ? (
            pageControl(p, p, `inline-flex h-8 w-8 items-center justify-center rounded text-xs font-semibold ${p === page
                ? "bg-brand-primary text-white shadow-sm"
                : "border border-gray-200 text-gray-700 hover:bg-gray-100"
                }`, `Trang ${p}`)
          ) : (
            <span key={idx} className="px-1 text-xs text-gray-400">
              ...
            </span>
          )
        )}

        {pageControl(page + 1, <>Sau <FiArrowRight aria-hidden="true" /></>, arrowClass, "Trang tiếp", page >= totalPages)}
      </div>
    </nav>
  );
}
