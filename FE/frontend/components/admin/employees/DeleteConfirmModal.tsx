"use client";

import { FiAlertTriangle } from "react-icons/fi";
import { useState } from "react";
import { Employee } from "@/types";

interface DeleteConfirmModalProps {
  isOpen: boolean;
  onClose: () => void;
  employee: Employee | null;
  onConfirmDeactivate: (id: string) => Promise<{ success: boolean; message?: string }>;
}

export function DeleteConfirmModal({
  isOpen,
  onClose,
  employee,
  onConfirmDeactivate,
}: DeleteConfirmModalProps) {
  const [isDeactivating, setIsDeactivating] = useState(false);

  if (!isOpen || !employee) return null;
  const employeeId = employee.id;

  async function handleDeactivate() {
    setIsDeactivating(true);
    const response = await onConfirmDeactivate(employeeId);
    setIsDeactivating(false);
    if (response.success) {
      onClose();
    }
  }

  return (
    <div className="fixed inset-0 z-50 overflow-y-auto bg-slate-900/60 backdrop-blur-sm flex items-center justify-center p-4 animate-in fade-in duration-200">
      <div
        className="bg-white rounded-2xl shadow-2xl border border-gray-100 w-full max-w-md overflow-hidden transform transition-all animate-in zoom-in-95 duration-200"
        role="dialog"
        aria-modal="true"
      >
        <div className="p-6 text-center">
          {/* Warning Icon */}
          <div className="w-14 h-14 rounded-full bg-rose-100 text-rose-600 flex items-center justify-center mx-auto mb-4 text-2xl font-bold">
            <FiAlertTriangle aria-hidden="true" className="inline-block shrink-0 align-middle" />
          </div>

          <h3 className="text-lg font-bold text-gray-900 mb-2">
            Xác nhận nghỉ việc
          </h3>

          <p className="text-sm text-gray-600 mb-4 leading-relaxed">
            Bạn đang thao tác với nhân sự{" "}
            <span className="font-bold text-gray-900">{employee.name}</span> (Mã:{" "}
            <span className="font-semibold text-brand-primary">{employee.msnv}</span>).
          </p>
          <div className="flex flex-col gap-2.5">
            <button
              type="button"
              onClick={handleDeactivate}
              disabled={isDeactivating}
              className="w-full py-2.5 px-4 bg-amber-500 hover:bg-amber-600 text-white font-semibold rounded-xl text-sm transition-colors shadow-sm disabled:opacity-50 flex items-center justify-center gap-2 cursor-pointer"
            >
              {isDeactivating ? (
                <span>Đang xử lý...</span>
              ) : (
                <span>Chuyển sang Đã nghỉ việc</span>
              )}
            </button>

            <button
              type="button"
              onClick={onClose}
              disabled={isDeactivating}
              className="w-full py-2 px-4 text-gray-600 hover:bg-gray-100 rounded-xl text-sm font-medium transition-colors disabled:opacity-50 cursor-pointer"
            >
              Hủy bỏ
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
