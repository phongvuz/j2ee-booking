"use client";

import Link from "next/link";
import { BiError } from "react-icons/bi";

export default function ErrorScreen({ title, message, reference, onRetry }: {
  title: string;
  message: string;
  reference?: string;
  onRetry?: () => void;
}) {
  return (
    <div className="min-h-[60vh] bg-gray-50 flex flex-col items-center justify-center p-6 text-center">
      <div role="alert" className="mb-8 max-w-md">
        <div className="mx-auto mb-6 flex h-20 w-20 items-center justify-center rounded-full bg-red-100 text-4xl text-red-600 shadow-sm">
          <BiError aria-hidden="true" />
        </div>
        <h1 className="mb-2 text-3xl font-bold text-gray-900">{title}</h1>
        <p className="whitespace-pre-line text-sm text-gray-600">{message}</p>
        {reference && <p className="mt-2 text-sm text-gray-600">Mã lỗi <code>{reference}</code></p>}
      </div>
      <div className="flex flex-wrap justify-center gap-4">
        <button type="button" onClick={onRetry ?? (() => window.location.reload())}
          className="cursor-pointer rounded-lg bg-brand-primary px-6 py-2.5 font-semibold text-white hover:bg-brand-dark">
          Thử lại
        </button>
        <Link href="/" className="rounded-lg border border-gray-300 bg-white px-6 py-2.5 font-semibold text-gray-700 hover:bg-gray-50">
          Về trang chủ
        </Link>
      </div>
    </div>
  );
}
